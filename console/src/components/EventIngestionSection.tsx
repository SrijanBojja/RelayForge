import { useState, type FormEvent } from 'react';
import { ingestEvent, type IngestEventResult } from '../api';

interface EventIngestionSectionProps {
  tenantId: string;
  onTenantIdChange: (tenantId: string) => void;
  onEventIngested: () => void;
}

function generateIdempotencyKey(): string {
  return `evt-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
}

export function EventIngestionSection({
  tenantId,
  onTenantIdChange,
  onEventIngested,
}: EventIngestionSectionProps) {
  const [idempotencyKey, setIdempotencyKey] = useState(generateIdempotencyKey);
  const [eventType, setEventType] = useState('order.created');
  const [payloadText, setPayloadText] = useState('{\n  "orderId": 1001,\n  "amount": 49.99\n}');
  const [submitting, setSubmitting] = useState(false);
  const [clientError, setClientError] = useState<string | null>(null);
  const [result, setResult] = useState<IngestEventResult | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setClientError(null);
    setResult(null);

    let parsedPayload: unknown;
    try {
      parsedPayload = JSON.parse(payloadText);
    } catch {
      setClientError('Payload must be valid JSON.');
      return;
    }

    setSubmitting(true);
    try {
      const res = await ingestEvent({
        tenantId: tenantId.trim(),
        idempotencyKey: idempotencyKey.trim(),
        eventType: eventType.trim(),
        payload: parsedPayload,
      });
      setResult(res);
      if (res.statusCode === 202) {
        onEventIngested();
      }
    } catch (err) {
      setClientError(err instanceof Error ? err.message : 'Network error while ingesting event');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="bg-white border border-[#E5E7EB] rounded-md flex flex-col">
      <div className="px-4 py-3 border-b border-[#E5E7EB] flex items-center justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold text-[#111827]">Event Ingestion Tester</h2>
          <p className="text-xs text-[#4B5563]">Send events via POST /api/v1/events to test idempotency &amp; rate limits</p>
        </div>
        <button
          type="button"
          onClick={() => setIdempotencyKey(generateIdempotencyKey())}
          className="px-2.5 py-1 text-xs font-medium text-[#111827] bg-white border border-[#E5E7EB] rounded hover:bg-[#F9FAFB]"
        >
          New Key
        </button>
      </div>

      <form onSubmit={handleSubmit} className="p-4 space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <div>
            <label className="block text-xs font-medium text-[#4B5563] mb-1">Tenant ID</label>
            <input
              type="text"
              required
              value={tenantId}
              onChange={(e) => onTenantIdChange(e.target.value)}
              className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-[#4B5563] mb-1">Idempotency Key</label>
            <input
              type="text"
              required
              value={idempotencyKey}
              onChange={(e) => setIdempotencyKey(e.target.value)}
              className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-[#4B5563] mb-1">Event Type</label>
            <input
              type="text"
              required
              value={eventType}
              onChange={(e) => setEventType(e.target.value)}
              className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
            />
          </div>
        </div>

        <div>
          <label className="block text-xs font-medium text-[#4B5563] mb-1">Payload (JSON)</label>
          <textarea
            rows={4}
            required
            value={payloadText}
            onChange={(e) => setPayloadText(e.target.value)}
            className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
          />
        </div>

        <div className="flex items-center justify-between gap-3">
          <span className="text-[11px] text-[#4B5563]">
            Reuse the same key to verify <span className="font-mono">200 OK</span> deduplication.
          </span>
          <button
            type="submit"
            disabled={submitting}
            className="px-3 py-1.5 text-xs font-medium text-white bg-[#2563EB] rounded hover:bg-[#1D4ED8] disabled:opacity-50"
          >
            {submitting ? 'Sending...' : 'Send Event'}
          </button>
        </div>

        {clientError && (
          <div className="px-3 py-2 text-xs bg-red-50 border border-red-200 text-red-800 rounded">
            {clientError}
          </div>
        )}

        {result && result.statusCode === 202 && result.data && (
          <div className="px-3 py-2 text-xs bg-emerald-50 border border-emerald-200 text-emerald-900 rounded space-y-1">
            <div className="font-medium">
              <span className="font-mono">202 Accepted</span> — Event queued for delivery
            </div>
            <div className="font-mono text-[11px]">
              eventId: {result.data.eventId} | attempts: {result.data.deliveryAttemptIds.length}
            </div>
          </div>
        )}

        {result && result.statusCode === 200 && result.data && (
          <div className="px-3 py-2 text-xs bg-amber-50 border border-amber-200 text-amber-900 rounded space-y-1">
            <div className="font-medium">
              <span className="font-mono">200 OK</span> — Duplicate idempotency key (not republished)
            </div>
            <div className="font-mono text-[11px]">existing eventId: {result.data.eventId}</div>
          </div>
        )}

        {result && result.statusCode === 429 && (
          <div className="px-3 py-2 text-xs bg-red-50 border border-red-200 text-red-900 rounded space-y-1">
            <div className="font-medium">
              <span className="font-mono">429 Too Many Requests</span> — Rate limit exceeded
              {result.retryAfter ? ` (Retry-After: ${result.retryAfter}s)` : ''}
            </div>
            {result.errorDetail && <div className="text-[11px]">{result.errorDetail}</div>}
          </div>
        )}

        {result && result.statusCode !== 200 && result.statusCode !== 202 && result.statusCode !== 429 && (
          <div className="px-3 py-2 text-xs bg-red-50 border border-red-200 text-red-800 rounded">
            <span className="font-mono font-medium">HTTP {result.statusCode}</span> — {result.errorDetail}
          </div>
        )}
      </form>
    </section>
  );
}
