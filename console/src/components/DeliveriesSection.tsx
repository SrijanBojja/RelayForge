import { useEffect, useState } from 'react';
import { listDeliveries, replayDelivery } from '../api';
import type { DeliveryAttemptResponse, DeliveryStatus, PageResponse } from '../types';
import { StatusBadge } from './StatusBadge';

type StatusFilter = 'ALL' | 'PENDING' | 'RETRYING' | 'DELIVERED' | 'DLQ';

const FILTER_TABS: StatusFilter[] = ['ALL', 'PENDING', 'RETRYING', 'DELIVERED', 'DLQ'];

interface DeliveriesSectionProps {
  refreshSignal: number;
}

export function DeliveriesSection({ refreshSignal }: DeliveriesSectionProps) {
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ALL');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<DeliveryAttemptResponse> | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [replayingIds, setReplayingIds] = useState<Set<string>>(new Set());
  const [feedback, setFeedback] = useState<{ kind: 'success' | 'conflict' | 'error'; text: string } | null>(null);

  async function fetchDeliveries(filter: StatusFilter, pageNum: number) {
    setLoading(true);
    setError(null);
    try {
      const res = await listDeliveries(filter as DeliveryStatus | 'ALL', pageNum, 15);
      setData(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load deliveries');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void fetchDeliveries(statusFilter, page);
  }, [statusFilter, page, refreshSignal]);

  function handleTabChange(tab: StatusFilter) {
    setStatusFilter(tab);
    setPage(0);
    setFeedback(null);
  }

  async function handleReplay(id: string) {
    if (replayingIds.has(id)) return;

    setReplayingIds((prev) => new Set(prev).add(id));
    setFeedback(null);
    try {
      const res = await replayDelivery(id);
      if (res.statusCode === 202) {
        setFeedback({
          kind: 'success',
          text: `202 Accepted — Requeued delivery ${id} as PENDING.`,
        });
      } else if (res.statusCode === 409) {
        setFeedback({
          kind: 'conflict',
          text: `409 Conflict — ${res.errorDetail ?? 'Attempt is no longer in DLQ.'}`,
        });
      } else {
        setFeedback({
          kind: 'error',
          text: `HTTP ${res.statusCode} — ${res.errorDetail ?? 'Replay failed.'}`,
        });
      }
      await fetchDeliveries(statusFilter, page);
    } catch (err) {
      setFeedback({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Network error during replay',
      });
    } finally {
      setReplayingIds((prev) => {
        const next = new Set(prev);
        next.delete(id);
        return next;
      });
    }
  }

  const attempts = data?.content ?? [];
  const totalPages = data?.totalPages ?? 0;
  const totalElements = data?.totalElements ?? 0;

  return (
    <section className="bg-white border border-[#E5E7EB] rounded-md">
      <div className="px-4 py-3 border-b border-[#E5E7EB] flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-sm font-semibold text-[#111827]">Delivery Attempts &amp; DLQ</h2>
          <p className="text-xs text-[#4B5563]">
            Monitor delivery state, inspect failures, and replay DLQ attempts ({totalElements} total)
          </p>
        </div>
        <button
          type="button"
          onClick={() => void fetchDeliveries(statusFilter, page)}
          disabled={loading}
          className="px-2.5 py-1 text-xs font-medium text-[#111827] bg-white border border-[#E5E7EB] rounded hover:bg-[#F9FAFB] disabled:opacity-50"
        >
          {loading ? 'Refreshing...' : 'Refresh'}
        </button>
      </div>

      <div className="px-4 border-b border-[#E5E7EB] flex items-center gap-4 overflow-x-auto">
        {FILTER_TABS.map((tab) => {
          const active = tab === statusFilter;
          return (
            <button
              key={tab}
              type="button"
              onClick={() => handleTabChange(tab)}
              className={`py-2.5 text-xs font-medium border-b-2 whitespace-nowrap transition-colors ${
                active
                  ? 'border-[#2563EB] text-[#2563EB]'
                  : 'border-transparent text-[#4B5563] hover:text-[#111827]'
              }`}
            >
              {tab}
            </button>
          );
        })}
      </div>

      {feedback && (
        <div
          className={`mx-4 mt-3 px-3 py-2 text-xs rounded border ${
            feedback.kind === 'success'
              ? 'bg-emerald-50 border-emerald-200 text-emerald-900'
              : feedback.kind === 'conflict'
                ? 'bg-amber-50 border-amber-200 text-amber-900'
                : 'bg-red-50 border-red-200 text-red-800'
          }`}
        >
          {feedback.text}
        </div>
      )}

      {error && (
        <div className="mx-4 mt-3 px-3 py-2 text-xs bg-red-50 border border-red-200 text-red-800 rounded">
          {error}
        </div>
      )}

      <div className="overflow-x-auto mt-2">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="border-y border-[#E5E7EB] bg-[#F9FAFB] text-[11px] font-medium text-[#4B5563] uppercase tracking-wider">
              <th className="py-2 px-3">Attempt ID</th>
              <th className="py-2 px-3">Event ID</th>
              <th className="py-2 px-3">Status</th>
              <th className="py-2 px-3">Tries</th>
              <th className="py-2 px-3">HTTP</th>
              <th className="py-2 px-3">Last Error</th>
              <th className="py-2 px-3">Updated</th>
              <th className="py-2 px-3 text-right">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#E5E7EB] text-xs">
            {attempts.length === 0 ? (
              <tr>
                <td colSpan={8} className="py-8 px-3 text-center text-[#4B5563]">
                  {loading ? 'Loading delivery attempts...' : 'No delivery attempts found for this filter.'}
                </td>
              </tr>
            ) : (
              attempts.map((row) => {
                const isReplaying = replayingIds.has(row.id);
                return (
                  <tr key={row.id} className="hover:bg-[#F9FAFB]">
                    <td className="py-2 px-3 font-mono text-[11px] text-[#111827] whitespace-nowrap" title={row.id}>
                      {row.id.slice(0, 8)}...
                    </td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#4B5563] whitespace-nowrap" title={row.eventId}>
                      {row.eventId.slice(0, 8)}...
                    </td>
                    <td className="py-2 px-3 whitespace-nowrap">
                      <StatusBadge status={row.status} />
                    </td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#111827]">{row.attemptCount}</td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#111827]">
                      {row.lastHttpStatus ?? '—'}
                    </td>
                    <td
                      className="py-2 px-3 font-mono text-[11px] text-[#4B5563] max-w-[260px] truncate"
                      title={row.lastError ?? ''}
                    >
                      {row.lastError ?? '—'}
                    </td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#4B5563] whitespace-nowrap">
                      {new Date(row.updatedAt).toLocaleString()}
                    </td>
                    <td className="py-2 px-3 text-right whitespace-nowrap">
                      {row.status === 'DLQ' ? (
                        <button
                          type="button"
                          disabled={isReplaying}
                          onClick={() => void handleReplay(row.id)}
                          className="px-2.5 py-1 text-[11px] font-medium text-white bg-[#0F172A] rounded hover:bg-[#1E293B] disabled:opacity-50"
                        >
                          {isReplaying ? 'Replaying...' : 'Replay'}
                        </button>
                      ) : (
                        <span className="text-[11px] text-[#9CA3AF]">—</span>
                      )}
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      <div className="px-4 py-2.5 border-t border-[#E5E7EB] flex items-center justify-between text-xs text-[#4B5563]">
        <span>
          Page <span className="font-mono text-[#111827]">{totalPages === 0 ? 0 : page + 1}</span> of{' '}
          <span className="font-mono text-[#111827]">{totalPages}</span>
        </span>
        <div className="flex items-center gap-2">
          <button
            type="button"
            disabled={loading || page <= 0}
            onClick={() => setPage((p) => Math.max(0, p - 1))}
            className="px-2.5 py-1 text-xs font-medium text-[#111827] bg-white border border-[#E5E7EB] rounded hover:bg-[#F9FAFB] disabled:opacity-40"
          >
            Previous
          </button>
          <button
            type="button"
            disabled={loading || data === null || data.last}
            onClick={() => setPage((p) => p + 1)}
            className="px-2.5 py-1 text-xs font-medium text-[#111827] bg-white border border-[#E5E7EB] rounded hover:bg-[#F9FAFB] disabled:opacity-40"
          >
            Next
          </button>
        </div>
      </div>
    </section>
  );
}
