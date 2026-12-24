# RelayForge Console

Operator UI for managing webhook endpoints, testing idempotent event ingestion & rate limits, and inspecting/replaying DLQ delivery attempts.

## Running Locally

```bash
cd console
npm install
npm run dev
```

The dev server starts on `http://localhost:5173` and proxies `/api` and `/actuator` requests to `http://localhost:8080`.
To target a different API origin without the Vite proxy, set `VITE_API_BASE_URL` (e.g. `VITE_API_BASE_URL=http://localhost:8080`).
