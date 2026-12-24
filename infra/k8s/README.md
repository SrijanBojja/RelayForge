# RelayForge Kubernetes / Helm Deployment

Helm v3 chart for deploying `api-service`, `worker-service`, and `console` under `infra/k8s/relayforge/`.

## Prerequisites

- Kubernetes cluster (`1.26+`) with `postgres`, `rabbitmq`, and `redis` reachable at the hostnames configured in `values.yaml`.
- Helm v3 installed locally.

## Validate & Render

```bash
helm lint infra/k8s/relayforge
helm template relayforge infra/k8s/relayforge \
  --set secrets.postgresPassword=relay_dev_password \
  --set secrets.rabbitmqPassword=relay_dev_password
```

## Install / Upgrade (Dry-Run & Apply)

```bash
helm upgrade --install relayforge infra/k8s/relayforge \
  --namespace relayforge --create-namespace \
  --set secrets.postgresPassword=<POSTGRES_PASSWORD> \
  --set secrets.rabbitmqPassword=<RABBITMQ_PASSWORD> \
  --dry-run --debug
```

Remove `--dry-run --debug` to apply. To enable HorizontalPodAutoscalers:

```bash
helm upgrade --install relayforge infra/k8s/relayforge \
  --namespace relayforge --create-namespace \
  --set apiService.autoscaling.enabled=true \
  --set workerService.autoscaling.enabled=true \
  --set secrets.postgresPassword=<POSTGRES_PASSWORD> \
  --set secrets.rabbitmqPassword=<RABBITMQ_PASSWORD>
```
