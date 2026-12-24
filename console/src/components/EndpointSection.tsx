import { useEffect, useState, type FormEvent } from 'react';
import { listEndpoints, registerEndpoint } from '../api';
import type { EndpointResponse } from '../types';

interface EndpointSectionProps {
  tenantId: string;
  onTenantIdChange: (tenantId: string) => void;
}

export function EndpointSection({ tenantId, onTenantIdChange }: EndpointSectionProps) {
  const [targetUrl, setTargetUrl] = useState('https://httpbin.org/post');
  const [signingSecret, setSigningSecret] = useState('');
  const [endpoints, setEndpoints] = useState<EndpointResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [createdBanner, setCreatedBanner] = useState<EndpointResponse | null>(null);
  const [revealedIds, setRevealedIds] = useState<Set<string>>(new Set());

  async function fetchEndpoints(currentTenant: string) {
    const trimmed = currentTenant.trim();
    if (!trimmed) {
      setEndpoints([]);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const data = await listEndpoints(trimmed);
      setEndpoints(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load endpoints');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void fetchEndpoints(tenantId);
  }, []);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    setCreatedBanner(null);
    try {
      const created = await registerEndpoint({
        tenantId: tenantId.trim(),
        targetUrl: targetUrl.trim(),
        signingSecret: signingSecret.trim() || undefined,
      });
      setCreatedBanner(created);
      setSigningSecret('');
      await fetchEndpoints(tenantId);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to register endpoint');
    } finally {
      setSubmitting(false);
    }
  }

  function toggleReveal(id: string) {
    setRevealedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  return (
    <section className="bg-white border border-[#E5E7EB] rounded-md flex flex-col">
      <div className="px-4 py-3 border-b border-[#E5E7EB] flex items-center justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold text-[#111827]">Webhook Endpoints</h2>
          <p className="text-xs text-[#4B5563]">Register destinations and inspect active tenant endpoints</p>
        </div>
        <button
          type="button"
          onClick={() => void fetchEndpoints(tenantId)}
          disabled={loading}
          className="px-2.5 py-1 text-xs font-medium text-[#111827] bg-white border border-[#E5E7EB] rounded hover:bg-[#F9FAFB] disabled:opacity-50"
        >
          {loading ? 'Loading...' : 'Refresh'}
        </button>
      </div>

      <form onSubmit={handleSubmit} className="p-4 border-b border-[#E5E7EB] space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-xs font-medium text-[#4B5563] mb-1">Tenant ID</label>
            <input
              type="text"
              required
              value={tenantId}
              onChange={(e) => onTenantIdChange(e.target.value)}
              placeholder="tenant-demo"
              className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-[#4B5563] mb-1">
              Signing Secret <span className="font-normal text-[#6B7280]">(optional)</span>
            </label>
            <input
              type="text"
              value={signingSecret}
              onChange={(e) => setSigningSecret(e.target.value)}
              placeholder="Auto-generated if blank"
              className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
            />
          </div>
        </div>

        <div className="flex flex-col sm:flex-row gap-2">
          <div className="flex-1">
            <label className="block text-xs font-medium text-[#4B5563] mb-1">Target URL</label>
            <input
              type="url"
              required
              value={targetUrl}
              onChange={(e) => setTargetUrl(e.target.value)}
              placeholder="https://example.com/webhooks"
              className="w-full px-2.5 py-1.5 text-xs font-mono bg-white border border-[#E5E7EB] rounded focus:outline-none focus:border-[#2563EB]"
            />
          </div>
          <div className="flex items-end">
            <button
              type="submit"
              disabled={submitting}
              className="w-full sm:w-auto px-3 py-1.5 text-xs font-medium text-white bg-[#2563EB] rounded hover:bg-[#1D4ED8] disabled:opacity-50"
            >
              {submitting ? 'Registering...' : 'Register Endpoint'}
            </button>
          </div>
        </div>

        {createdBanner && (
          <div className="px-3 py-2 text-xs bg-emerald-50 border border-emerald-200 text-emerald-900 rounded">
            Registered endpoint <span className="font-mono font-medium">{createdBanner.id}</span> (secret:{' '}
            <span className="font-mono">{createdBanner.signingSecret}</span>)
          </div>
        )}

        {error && (
          <div className="px-3 py-2 text-xs bg-red-50 border border-red-200 text-red-800 rounded">
            {error}
          </div>
        )}
      </form>

      <div className="overflow-x-auto">
        <table className="w-full text-left border-collapse">
          <thead>
            <tr className="border-b border-[#E5E7EB] bg-[#F9FAFB] text-[11px] font-medium text-[#4B5563] uppercase tracking-wider">
              <th className="py-2 px-3">Endpoint ID</th>
              <th className="py-2 px-3">Target URL</th>
              <th className="py-2 px-3">Secret</th>
              <th className="py-2 px-3">Created</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#E5E7EB] text-xs">
            {endpoints.length === 0 ? (
              <tr>
                <td colSpan={4} className="py-6 px-3 text-center text-[#4B5563]">
                  {loading ? 'Loading endpoints...' : `No active endpoints for "${tenantId}"`}
                </td>
              </tr>
            ) : (
              endpoints.map((ep) => {
                const revealed = revealedIds.has(ep.id);
                return (
                  <tr key={ep.id} className="hover:bg-[#F9FAFB]">
                    <td className="py-2 px-3 font-mono text-[11px] text-[#111827] whitespace-nowrap">
                      {ep.id.slice(0, 8)}...
                    </td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#111827] max-w-[220px] truncate" title={ep.targetUrl}>
                      {ep.targetUrl}
                    </td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#4B5563] whitespace-nowrap">
                      <button
                        type="button"
                        onClick={() => toggleReveal(ep.id)}
                        className="hover:text-[#111827] underline decoration-dotted"
                        title="Click to toggle signing secret"
                      >
                        {revealed ? ep.signingSecret : `${ep.signingSecret.slice(0, 10)}••••`}
                      </button>
                    </td>
                    <td className="py-2 px-3 font-mono text-[11px] text-[#4B5563] whitespace-nowrap">
                      {new Date(ep.createdAt).toLocaleTimeString()}
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}
