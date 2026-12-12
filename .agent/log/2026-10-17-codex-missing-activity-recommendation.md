---
agent: "gpt-6"
session: "missing-activity-recommendation"
started: "2026-10-17"
ended: "2026-10-17"
scope: "Read-only activity/recommendation APIs, RabbitMQ metadata/logs, application flow, .agent/BOARD.md"
status: "done"
skills: ""
---

## Task
Find why GET recommendation for activity 6ad089310ec13d7727ec8053 returns not found.

## Verified
- GET localhost:8082/api/activities/6ad089310ec13d7727ec8053 -> 200; activity exists, RUNNING, created 2026-10-15T15:05:05.859, userId 08cbe72d-7f15-4c8e-9b1c-6fb4c3d890df.
- GET localhost:8083/api/recommendations/activity/6ad089310ec13d7727ec8053 -> 404 with the user's exact not-found message. The repository query completed; this is not a connection timeout.
- GET recommendations for the owner returns nine saved recommendations, none matching this activity. Earliest returned record is for activity 6ad0897a0ec13d7727ec8055, created 2026-10-15T15:06:36.088. Later records extend through 2026-10-16.
- GET recommendation for known existing activity 6ad1e7780ec13d7727ec805d -> 200.
- Docker logs show RabbitMQ started its AMQP listener at 2026-10-15T08:06:16Z / 15:06:16 Asia/Bangkok, after the missing activity was created. The earlier confirmed broker outage prevented publishing at that time.
- Current broker is healthy; activity-queue has one consumer, zero ready messages and zero unacknowledged messages.
- Source flow saves an activity before RabbitTemplate.convertAndSend. A publish exception returns an error after the database insert; no automatic replay of existing activity documents exists. Recommendation GET only reads the recommendations collection.

## Conclusion
The chronology and confirmed prior publish failure explain this historical record: the activity was saved while RabbitMQ was unavailable, so its event did not reach AI processing. Existing later recommendations and the live queue show the current pipeline is operating for other records.

## Left / next
- To generate the missing recommendation, explicitly replay an event for the existing activity ID rather than creating a duplicate activity. No message was published and no Gemini request, data mutation or application code change was performed by this diagnosis.
