---
agent: "gpt-6-astra"
session: ""
started: "2026-10-01T0512Z"
ended: "2026-10-01T0515Z"
scope: "activity-service/docker-compose.yml, activity-service/rabbitmq.conf, .agent/BOARD.md"
status: "done"
skills: ""
---

## Task
Fix guest/guest unauthorized login and honor the request to use default local RabbitMQ credentials.

## Did
- Found broker had only fitness user; activity application YAML used guest/guest and Docker logs showed repeated guest authentication failures.
- Set Compose default credentials to guest/guest and added local RabbitMQ config allowing host-to-container guest access.
- Added guest to existing broker volume with administrator tag and permissions; recreated only container, preserving volume.

## Verified
- `docker compose -f activity-service/docker-compose.yml config -q` passed.
- Docker container reported healthy after recreation.
- `rabbitmqctl authenticate_user guest guest` succeeded.
- Host-side Management API `/api/overview` returned HTTP 200 using guest/guest.

## Left / next
- User may need to log out/reopen browser if it cached the earlier rejected credentials.
