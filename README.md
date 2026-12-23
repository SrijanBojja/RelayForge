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
