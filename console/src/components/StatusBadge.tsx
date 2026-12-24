import type { DeliveryStatus } from '../types';

const STATUS_STYLES: Record<DeliveryStatus, string> = {
  DELIVERED: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  RETRYING: 'bg-amber-50 text-amber-800 border-amber-200',
  PENDING: 'bg-slate-100 text-slate-700 border-slate-200',
  DLQ: 'bg-red-50 text-red-800 border-red-200',
  FAILED: 'bg-red-50 text-red-800 border-red-200',
};

export function StatusBadge({ status }: { status: DeliveryStatus }) {
  return (
    <span
      className={`inline-flex items-center px-2 py-0.5 rounded text-[11px] font-medium border font-mono tracking-tight ${STATUS_STYLES[status]}`}
    >
      {status}
    </span>
  );
}
