# RelayForge

RelayForge is a cloud-native webhook and event delivery engine.

## Repository Structure

```text
relayforge/
├── api-service/      # Ingestion and management API service
├── worker-service/   # Asynchronous webhook delivery workers
├── console/          # Web console UI
├── infra/            # Local Docker Compose, Prometheus, and Kubernetes configs
│   ├── docker-compose.yml
│   ├── k8s/
│   └── prometheus/
└── load-tests/       # Load and performance test suites
```

## Local Infrastructure

Start PostgreSQL, RabbitMQ, and Redis using Docker Compose from the `infra/` directory:

```bash
cd infra
docker compose up -d
```

Service endpoints:
- **PostgreSQL 16**: `localhost:5432` (db: `relayforge`, user: `relay`)
- **RabbitMQ 3.13**: `localhost:5672` (AMQP), `http://localhost:15672` (Management UI, user: `relay`)
- **Redis 7**: `localhost:6379`

## End-to-End Smoke Test

Start both services in separate terminals after starting the Docker infrastructure:

```bash
cd api-service && mvn spring-boot:run
```

```bash
cd worker-service && mvn spring-boot:run
```

### 1. Register a Webhook Endpoint

PowerShell:
```powershell
$endpoint = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/v1/endpoints" `
  -ContentType "application/json" `
  -Body '{"tenantId":"tenant-demo","targetUrl":"https://httpbin.org/post"}'
$endpoint
```

`curl`:
```bash
curl -s -X POST http://localhost:8080/api/v1/endpoints \
  -H "Content-Type: application/json" \
  -d '{"tenantId":"tenant-demo","targetUrl":"https://httpbin.org/post"}'
```

### 2. Idempotent Event Ingestion

Send the same `idempotencyKey` twice. The first call returns `202 Accepted` (`duplicate: false`) and enqueues delivery; the second returns `200 OK` (`duplicate: true`) with the same `eventId` without republishing.

PowerShell:
```powershell
$body = '{"tenantId":"tenant-demo","idempotencyKey":"order-1001","eventType":"order.created","payload":{"orderId":1001,"amount":49.99}}'
$first = Invoke-WebRequest -Method Post -Uri "http://localhost:8080/api/v1/events" -ContentType "application/json" -Body $body
$first.StatusCode; $first.Content

$second = Invoke-WebRequest -Method Post -Uri "http://localhost:8080/api/v1/events" -ContentType "application/json" -Body $body
$second.StatusCode; $second.Content
```

`curl`:
```bash
curl -i -X POST http://localhost:8080/api/v1/events \
  -H "Content-Type: application/json" \
  -d '{"tenantId":"tenant-demo","idempotencyKey":"order-1001","eventType":"order.created","payload":{"orderId":1001,"amount":49.99}}'

curl -i -X POST http://localhost:8080/api/v1/events \
  -H "Content-Type: application/json" \
  -d '{"tenantId":"tenant-demo","idempotencyKey":"order-1001","eventType":"order.created","payload":{"orderId":1001,"amount":49.99}}'
```

### 3. Poll Delivery Status

Use an ID from `deliveryAttemptIds` returned by the first `POST /api/v1/events` response:

PowerShell:
```powershell
$attemptId = ($first.Content | ConvertFrom-Json).deliveryAttemptIds[0]
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/deliveries/$attemptId"
```

`curl`:
```bash
curl -s http://localhost:8080/api/v1/deliveries/<attemptId>
```

### 4. DLQ Verification

Register an unreachable endpoint (e.g. `http://localhost:59999/webhook`), ingest a new event, and wait ~10 seconds for all 3 attempts (2s + 4s backoff):

PowerShell:
```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/v1/endpoints" `
  -ContentType "application/json" `
  -Body '{"tenantId":"tenant-dlq","targetUrl":"http://localhost:59999/webhook"}'

$dlqEvent = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/v1/events" `
  -ContentType "application/json" `
  -Body '{"tenantId":"tenant-dlq","idempotencyKey":"dlq-test-1","eventType":"order.failed","payload":{"orderId":999}}'

Start-Sleep -Seconds 10
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/deliveries/$($dlqEvent.deliveryAttemptIds[0])"
```

`curl`:
```bash
curl -s -X POST http://localhost:8080/api/v1/endpoints \
  -H "Content-Type: application/json" \
  -d '{"tenantId":"tenant-dlq","targetUrl":"http://localhost:59999/webhook"}'

curl -s -X POST http://localhost:8080/api/v1/events \
  -H "Content-Type: application/json" \
  -d '{"tenantId":"tenant-dlq","idempotencyKey":"dlq-test-1","eventType":"order.failed","payload":{"orderId":999}}'

# After ~10 seconds, status will be "DLQ" with attemptCount = 3
curl -s http://localhost:8080/api/v1/deliveries/<attemptId>

# Inspect DLQ message count via RabbitMQ Management API
curl -s -u relay:relay_dev_password http://localhost:15672/api/queues/%2F/relayforge.delivery.dlq
```
