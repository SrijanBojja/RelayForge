export type DeliveryStatus = 'PENDING' | 'RETRYING' | 'DELIVERED' | 'FAILED' | 'DLQ';

export interface EndpointResponse {
  id: string;
  tenantId: string;
  targetUrl: string;
  signingSecret: string;
  active: boolean;
  createdAt: string;
}

export interface CreateEndpointRequest {
  tenantId: string;
  targetUrl: string;
  signingSecret?: string;
}

export interface IngestEventRequest {
  tenantId: string;
  idempotencyKey: string;
  eventType: string;
  payload: unknown;
}

export interface IngestEventResponse {
  eventId: string;
  duplicate: boolean;
  deliveryAttemptIds: string[];
}

export interface DeliveryAttemptResponse {
  id: string;
  eventId: string;
  endpointId: string;
  status: DeliveryStatus;
  attemptCount: number;
  lastHttpStatus: number | null;
  lastError: string | null;
  nextRetryAt: string | null;
  updatedAt: string;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}
