---
agent: "gpt-6"
session: "rabbitmq-stale-mount"
started: "2026-10-15"
ended: "2026-10-15"
scope: "Read-only Docker and RabbitMQ configuration diagnosis, .agent/BOARD.md"
status: "done"
skills: ""
---

## Task
Explain the AI-service AmqpConnectException / localhost:5672 connection refused loop.

## Findings and verification
- Config Server AI YAML correctly points to localhost:5672 and the activity-queue listener retries when the broker is unavailable.
- A direct TCP connection to localhost:5672 was refused.
- Elevated docker ps confirmed Docker is operational, with Keycloak and PostgreSQL running; com.docker.service being Stopped alone does not mean Docker Desktop's Linux daemon is unavailable.
- fitness-activity-rabbitmq is Exited (127), not running. docker inspect State.Error shows container init fails mounting the stale source /run/desktop/mnt/host/d/Learning/fitness-web/activity-service/rabbitmq.conf to /etc/rabbitmq/rabbitmq.conf with a file/directory type mismatch.
- Current repo is D:/Learning/fitness-web-be and its activity-service/rabbitmq.conf exists. Docker container metadata still references the old fitness-web project path.
- Existing Compose project is activity-service; the data volume is activity-service_rabbitmq_data. Current activity-service/docker-compose.yml resolves its relative config bind to the correct current directory and reuses the same named data volume.
- Historical broker logs show guest authentication succeeded before this startup/mount problem. The current error happens before AMQP authentication.

## Left / next
- Run from current repository: docker compose -f activity-service/docker-compose.yml up -d --force-recreate rabbitmq.
- Verify broker health/listener and AI consumer recovery after recreation. Do not remove the existing named data volume.
- No application code, credentials, Docker containers, services or volumes were changed by this diagnosis.
