import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const TARGET_URL = __ENV.TARGET_URL || 'https://httpbin.org/post';
const TENANT_PREFIX = __ENV.TENANT_PREFIX || 'k6-tenant';

// Treat 200 (duplicate), 202 (accepted), and 429 (expected rate-limit) as non-failure HTTP statuses
http.setResponseCallback(http.expectedStatuses(200, 202, 429));

const acceptedEvents = new Counter('relayforge_events_accepted');
const duplicateEvents = new Counter('relayforge_events_duplicate');
const rateLimitedEvents = new Counter('relayforge_events_rate_limited');

export const options = {
  scenarios: {
    ingest_ramping: {
      executor: 'ramping-vus',
      exec: 'ingestRamping',
      startVUs: 1,
      stages: [
        { duration: '15s', target: 5 },   // smoke
        { duration: '30s', target: 20 },  // sustained
        { duration: '15s', target: 50 },  // spike
        { duration: '15s', target: 0 },   // ramp-down
      ],
      gracefulRampDown: '5s',
    },
    idempotency_and_ratelimit: {
      executor: 'per-vu-iterations',
      exec: 'verifyIdempotencyAndRateLimit',
      vus: 1,
      iterations: 1,
      startTime: '5s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{scenario:ingest_ramping}': ['p(95)<500'],
    checks: ['rate>0.99'],
  },
};

const JSON_HEADERS = { 'Content-Type': 'application/json' };

export function setup() {
  const tenantId = `${TENANT_PREFIX}-load`;
  const res = http.post(
    `${BASE_URL}/api/v1/endpoints`,
    JSON.stringify({ tenantId, targetUrl: TARGET_URL }),
    { headers: JSON_HEADERS, expectedStatuses: http.expectedStatuses(200, 201) },
  );

  check(res, {
    'setup endpoint registered': (r) => r.status === 201 || r.status === 200,
  });

  return { tenantId };
}

export function ingestRamping(data) {
  // Shard tenantId across VUs so ramping load exercises ingestion throughput
  // without every VU colliding on a single 60 req/min bucket.
  const tenantId = `${data.tenantId}-vu-${__VU}`;
  const idempotencyKey = `k6-${__VU}-${__ITER}-${Date.now()}`;

  const payload = JSON.stringify({
    tenantId,
    idempotencyKey,
    eventType: 'order.created',
    payload: {
      orderId: __ITER,
      vu: __VU,
      ts: Date.now(),
    },
  });

  const res = http.post(`${BASE_URL}/api/v1/events`, payload, {
    headers: JSON_HEADERS,
  });

  if (res.status === 202) acceptedEvents.add(1);
  if (res.status === 200) duplicateEvents.add(1);
  if (res.status === 429) rateLimitedEvents.add(1);

  check(res, {
    'ingest returned 202 or 429': (r) => r.status === 202 || r.status === 429,
  });

  sleep(0.2);
}

export function verifyIdempotencyAndRateLimit() {
  const runId = Date.now();
  const idemTenant = `${TENANT_PREFIX}-idem-${runId}`;

  // 1. Register endpoint for idempotency check
  const epRes = http.post(
    `${BASE_URL}/api/v1/endpoints`,
    JSON.stringify({ tenantId: idemTenant, targetUrl: TARGET_URL }),
    { headers: JSON_HEADERS, expectedStatuses: http.expectedStatuses(201) },
  );
  check(epRes, {
    'idempotency endpoint created (201)': (r) => r.status === 201,
  });

  // 2. First event -> 202 Accepted
  const fixedKey = `idem-fixed-${runId}`;
  const eventBody = JSON.stringify({
    tenantId: idemTenant,
    idempotencyKey: fixedKey,
    eventType: 'invoice.paid',
    payload: { invoiceId: 'inv_123', amount: 100 },
  });

  const firstRes = http.post(`${BASE_URL}/api/v1/events`, eventBody, { headers: JSON_HEADERS });
  const firstJson = firstRes.json();
  check(firstRes, {
    'first ingest is 202 Accepted': (r) => r.status === 202,
    'first ingest duplicate is false': () => firstJson && firstJson.duplicate === false,
  });

  // 3. Repeat same idempotencyKey -> 200 OK with same eventId
  const dupRes = http.post(`${BASE_URL}/api/v1/events`, eventBody, { headers: JSON_HEADERS });
  const dupJson = dupRes.json();
  check(dupRes, {
    'duplicate ingest is 200 OK': (r) => r.status === 200,
    'duplicate flag is true': () => dupJson && dupJson.duplicate === true,
    'duplicate returns same eventId': () =>
      firstJson && dupJson && dupJson.eventId === firstJson.eventId,
  });

  // 4. Burst single tenant past 60 req/min default limit to observe 429 + Retry-After
  const burstTenant = `${TENANT_PREFIX}-burst-${runId}`;
  let observed429 = false;
  let hasRetryAfter = false;

  for (let i = 0; i < 65; i++) {
    const burstRes = http.post(
      `${BASE_URL}/api/v1/events`,
      JSON.stringify({
        tenantId: burstTenant,
        idempotencyKey: `burst-${runId}-${i}`,
        eventType: 'ping.test',
        payload: { seq: i },
      }),
      { headers: JSON_HEADERS },
    );
    if (burstRes.status === 429) {
      observed429 = true;
      if (burstRes.headers['Retry-After']) {
        hasRetryAfter = true;
      }
      rateLimitedEvents.add(1);
      break;
    }
  }

  check(null, {
    'burst triggered 429 Too Many Requests': () => observed429,
    '429 included Retry-After header': () => hasRetryAfter,
  });
}
