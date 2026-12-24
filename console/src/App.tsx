import { useEffect, useState } from 'react';
import { checkApiHealth } from './api';
import { DeliveriesSection } from './components/DeliveriesSection';
import { EndpointSection } from './components/EndpointSection';
import { EventIngestionSection } from './components/EventIngestionSection';

export default function App() {
  const [tenantId, setTenantId] = useState('tenant-demo');
  const [apiHealth, setApiHealth] = useState<'UP' | 'DOWN'>('DOWN');
  const [refreshSignal, setRefreshSignal] = useState(0);

  useEffect(() => {
    let active = true;
    const poll = async () => {
      const status = await checkApiHealth();
      if (active) setApiHealth(status);
    };
    void poll();
    const timer = setInterval(() => void poll(), 15000);
    return () => {
      active = false;
      clearInterval(timer);
    };
  }, []);

  return (
    <div className="min-h-screen bg-[#F9FAFB] text-[#111827]">
      <header className="bg-white border-b border-[#E5E7EB]">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-12 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <h1 className="text-sm font-semibold tracking-tight text-[#111827]">RelayForge Console</h1>
            <span className="text-xs text-[#4B5563] hidden sm:inline">Webhook &amp; Event Delivery Operations</span>
          </div>
          <div className="flex items-center gap-2 text-xs font-mono">
            <span
              className={`h-2 w-2 rounded-full ${
                apiHealth === 'UP' ? 'bg-emerald-600' : 'bg-red-500'
              }`}
            />
            <span className="text-[#4B5563]">API:</span>
            <span className={apiHealth === 'UP' ? 'text-emerald-800 font-medium' : 'text-red-700 font-medium'}>
              {apiHealth}
            </span>
          </div>
        </div>
      </header>

      <main className="max-w-7xl mx-auto px-4 sm:px-6 py-5 space-y-5">
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-5 items-start">
          <EndpointSection tenantId={tenantId} onTenantIdChange={setTenantId} />
          <EventIngestionSection
            tenantId={tenantId}
            onTenantIdChange={setTenantId}
            onEventIngested={() => setRefreshSignal((n) => n + 1)}
          />
        </div>

        <DeliveriesSection refreshSignal={refreshSignal} />
      </main>
    </div>
  );
}
