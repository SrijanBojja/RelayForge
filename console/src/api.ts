import type {
  CreateEndpointRequest,
  DeliveryAttemptResponse,
  DeliveryStatus,
  EndpointResponse,
  IngestEventRequest,
  IngestEventResponse,
  PageResponse,
} from './types';

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '');

async function parseErrorDetail(res: Response): Promise<string> {
  try {
    const body = (await res.json()) as {
      detail?: string;
      message?: string;
      errors?: Record<string, string>;
    };
    if (body.errors && Object.keys(body.errors).length > 0) {
      return Object.entries(body.errors)
        .map(([field, msg]) => `${field}: ${msg}`)
        .join('; ');
    }
    return body.detail || body.message || `HTTP ${res.status}`;
  } catch {
    return `HTTP ${res.status}`;
  }
}

export async function checkApiHealth(): Promise<'UP' | 'DOWN'> {
  try {
    const res = await fetch(`${API_BASE}/actuator/health`);
    if (!res.ok) return 'DOWN';
    const data = (await res.json()) as { status?: string };
    return data.status === 'UP' ? 'UP' : 'DOWN';
  } catch {
    return 'DOWN';
  }
}

export async function listEndpoints(tenantId: string): Promise<EndpointResponse[]> {
  const params = new URLSearchParams({ tenantId: tenantId.trim() });
  const res = await fetch(`${API_BASE}/api/v1/endpoints?${params.toString()}`);
  if (!res.ok) {
    throw new Error(await parseErrorDetail(res));
  }
  return (await res.json()) as EndpointResponse[];
}

export async function registerEndpoint(req: CreateEndpointRequest): Promise<EndpointResponse> {
  const res = await fetch(`${API_BASE}/api/v1/endpoints`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(req),
  });
  if (!res.ok) {
    throw new Error(await parseErrorDetail(res));
  }
  return (await res.json()) as EndpointResponse;
}

export interface IngestEventResult {
  statusCode: number;
  data?: IngestEventResponse;
  errorDetail?: string;
  retryAfter?: string | null;
}

export async function ingestEvent(req: IngestEventRequest): Promise<IngestEventResult> {
  const res = await fetch(`${API_BASE}/api/v1/events`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(req),
  });

  if (res.status === 202 || res.status === 200) {
    const data = (await res.json()) as IngestEventResponse;
    return { statusCode: res.status, data };
  }

  const retryAfter = res.headers.get('Retry-After');
  const errorDetail = await parseErrorDetail(res);
  return { statusCode: res.status, errorDetail, retryAfter };
}

export async function listDeliveries(
  status: DeliveryStatus | 'ALL',
  page: number,
  size = 15,
): Promise<PageResponse<DeliveryAttemptResponse>> {
  const params = new URLSearchParams({
    page: String(page),
    size: String(size),
  });
  if (status !== 'ALL') {
    params.set('status', status);
  }
  const res = await fetch(`${API_BASE}/api/v1/deliveries?${params.toString()}`);
  if (!res.ok) {
    throw new Error(await parseErrorDetail(res));
  }
  return (await res.json()) as PageResponse<DeliveryAttemptResponse>;
}

export interface ReplayResult {
  statusCode: number;
  data?: DeliveryAttemptResponse;
  errorDetail?: string;
}

export async function replayDelivery(id: string): Promise<ReplayResult> {
  const res = await fetch(`${API_BASE}/api/v1/deliveries/${encodeURIComponent(id)}/replay`, {
    method: 'POST',
  });
  if (res.ok) {
    return {
      statusCode: res.status,
      data: (await res.json()) as DeliveryAttemptResponse,
    };
  }
  return {
    statusCode: res.status,
    errorDetail: await parseErrorDetail(res),
  };
}
