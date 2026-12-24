# RelayForge Load Tests (k6)

Load and behavioral verification suite for `api-service` using [Grafana k6](https://k6.io/).

## Scenarios in `ingest-load.js`

1. **`ingest_ramping`**: Ramping virtual users (`1 -> 5` smoke, `20` sustained, `50` spike, `0` ramp-down) sending `POST /api/v1/events` with unique idempotency keys.
2. **`idempotency_and_ratelimit`**:
   - Registers a test endpoint and sends two identical `idempotencyKey` requests to verify `202 Accepted` followed by `200 OK` (`duplicate: true`, matching `eventId`).
   - Bursts a single tenant past the default `60 req/min` Redis limit to verify `429 Too Many Requests` with a `Retry-After` header.

## Running Locally

Ensure the stack is running (`docker compose up -d` in `infra/`, or `api-service` on `http://localhost:8080`), then run:

```bash
k6 run load-tests/ingest-load.js
```

Optional environment overrides:

```bash
k6 run -e BASE_URL=http://localhost:8080 -e TENANT_PREFIX=perf-run load-tests/ingest-load.js
```

## Interpreting Results with Prometheus & Grafana

- **k6 summary**:
  - `http_req_failed` should remain `< 1%` (expected `200`, `202`, and `429` responses are excluded via `http.expectedStatuses`).
  - `http_req_duration{scenario:ingest_ramping}` `p(95)` threshold is `< 500ms`.
  - `relayforge_events_accepted`, `relayforge_events_duplicate`, and `relayforge_events_rate_limited` show exact event counts.
- **Grafana (`http://localhost:3001`)**: Watch **HTTP Request Rate**, **HTTP Request Latency**, and **JVM Heap Memory Used** on the *RelayForge Service Overview* dashboard while the spike stage runs.
