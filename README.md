# RelayForge

[![RelayForge CI](https://github.com/<owner>/relayforge/actions/workflows/ci.yml/badge.svg)](https://github.com/<owner>/relayforge/actions/workflows/ci.yml)

RelayForge is a cloud-native webhook and event delivery engine built with Java 21 / Spring Boot 3, PostgreSQL, RabbitMQ, Redis, and a React + TypeScript operator console.

## Architecture Overview

| Component | Port | Responsibility & Key Guarantees |
| --- | --- | --- |
| `api-service` | `8080` | Endpoint registration, idempotent event ingestion (`UNIQUE (tenant_id, idempotency_key)`), Redis Lua per-tenant rate limiting (`429` + `Retry-After`), DLQ inspection & pessimistic-locked replay, Flyway migrations. |
| `worker-service` | `8081` | Consumes `relayforge.delivery.queue`, signs payloads (`X-RelayForge-Signature: sha256=<hex>`), enforces 3s connect / 5s read HTTP timeouts, exponential backoff + jitter retries (`< 3` attempts), and routes exhausted deliveries to `relayforge.delivery.dlq`. |
| `console` | `3000` (Nginx) / `5173` (Vite) | Utilitarian light-mode React operator UI for endpoint management, event ingestion testing, delivery status filtering, and DLQ replay. |
| `postgres` | `5432` | Durable state for `webhook_endpoints`, `events`, and `delivery_attempts`. |
| `rabbitmq` | `5672` / `15672` | Direct exchange `relayforge.events` -> `relayforge.delivery.queue` (`delivery.requested`), DLX `relayforge.dlx` -> `relayforge.delivery.dlq` (`delivery.failed`). |
| `redis` | `6379` | Atomic fixed-window rate-limit counters (`relayforge:ratelimit:{tenantId}:{window}`). |
| `prometheus` & `grafana` | `9090` / `3001` | Scrapes `/actuator/prometheus` and provisions the *RelayForge Service Overview* dashboard. |

## Repository Structure

```text
relayforge/
├── api-service/      # Spring Boot 3 ingestion, rate-limiting & DLQ replay API
├── worker-service/   # Spring Boot 3 RabbitMQ consumer & HMAC webhook delivery worker
├── console/          # Vite + React + TypeScript + Tailwind operator console
├── infra/            # Docker Compose, Prometheus, Grafana provisioning & Helm chart
│   ├── docker-compose.yml
│   ├── prometheus/
│   ├── grafana/
│   └── k8s/relayforge/
└── load-tests/       # Grafana k6 load & idempotency/rate-limit verification suite
```

## Quick Start (Docker Compose)

Build and start the full stack (`postgres`, `rabbitmq`, `redis`, `api-service`, `worker-service`, `console`, `prometheus`, `grafana`) from `infra/`:

```bash
cd infra
docker compose up --build -d
```

- **Operator Console**: `http://localhost:3000`
- **API Service**: `http://localhost:8080`
- **Worker Service**: `http://localhost:8081`
- **RabbitMQ Management**: `http://localhost:15672` (`relay` / `relay_dev_password`)
- **Prometheus**: `http://localhost:9090`
- **Grafana**: `http://localhost:3001` (`admin` / `relay_dev_password`)

To run only backing infrastructure for local IDE/Maven/Vite development:

```bash
cd infra
docker compose up -d postgres rabbitmq redis
```

## CI/CD

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs on every `push` and `pull_request` to `main`:
- **`api-service`**, **`worker-service`**: Java 21 (Temurin) + Maven cache, runs `mvn -B test`.
- **`console`**: Node 22 + npm cache, runs `npm ci` and `npm run build`.
- **`docker-build`**: Depends on all three jobs and builds images for `api-service`, `worker-service`, and `console` (`push: false`).

## Observability

Both `api-service` and `worker-service` expose Micrometer metrics at `/actuator/prometheus`. Prometheus scrapes both targets every `15s` ([`infra/prometheus/prometheus.yml`](infra/prometheus/prometheus.yml)), and Grafana auto-provisions the Prometheus datasource and **RelayForge Service Overview** dashboard ([`infra/grafana/dashboards/relayforge-overview.json`](infra/grafana/dashboards/relayforge-overview.json)) covering service health, HTTP request rate/latency, JVM heap, and GC pause rate.

## Load Testing

Run the Grafana k6 suite against `http://localhost:8080`:

```bash
k6 run load-tests/ingest-load.js
```

See [load-tests/README.md](load-tests/README.md) for scenarios (`ingest_ramping`, `idempotency_and_ratelimit`), thresholds, and Grafana correlation.

## Kubernetes (Helm)

Validate and dry-run the Helm chart under `infra/k8s/relayforge/`:

```bash
helm lint infra/k8s/relayforge
helm upgrade --install relayforge infra/k8s/relayforge --namespace relayforge --create-namespace --dry-run --debug
```

See [infra/k8s/README.md](infra/k8s/README.md) for HPA flags and secret overrides.

## Interview Trade-Offs

- **Idempotency & Post-Commit Publish**: `api-service` persists `events` + `PENDING` `delivery_attempts` inside a `TransactionTemplate` (backed by `UNIQUE (tenant_id, idempotency_key)` + `DataIntegrityViolationException` fallback) and publishes to RabbitMQ only after commit. This avoids double-publishing on duplicate requests; a full transactional outbox table + CDC/poller would further close the rare crash window between DB commit and broker publish.
- **Redis Lua Fixed-Window vs. Sliding-Window**: `RedisRateLimiter` uses an atomic Lua script (`INCR` + `EXPIRE` on first hit + `TTL`) for O(1) memory and single-round-trip enforcement. Fixed windows can allow up to 2x burst across a minute boundary; a sorted-set sliding window or token bucket trades extra Redis memory/CPU for smoother boundary smoothing.
- **Pessimistic Locking on DLQ Replay**: `POST /api/v1/deliveries/{id}/replay` acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) before transitioning `DLQ -> PENDING`, guaranteeing concurrent double-clicks return `409 Conflict` rather than publishing duplicate messages.
- **In-Memory Retry Timer vs. DB Poller / Delayed Exchange**: `worker-service` schedules `< 3` backoff retries via `TaskScheduler` while updating `next_retry_at` in PostgreSQL, keeping consumer threads non-blocking without extra broker plugins. For multi-hour retries or pod restarts mid-backoff, a PostgreSQL `next_retry_at` sweeper or RabbitMQ dead-letter TTL queue provides durable retry scheduling.
