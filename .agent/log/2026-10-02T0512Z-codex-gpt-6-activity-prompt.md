---
agent: "gpt-6-astra"
session: ""
started: "2026-10-02T0508Z"
ended: "2026-10-02T0512Z"
scope: "ai-service/src/main/java/com/fitness/ai_service/application/services/ActivityAiService.java, ai-service/src/main/java/com/fitness/ai_service/domain/models/Activity.java"
status: "done"
skills: ""
---

## Task
Write a stronger createPromptForActivity prompt based on the course example and current activity/recommendation models.

## Did
- Filled the empty prompt method with activity type, duration, estimated calories and available additional metrics.
- Asked Gemini for only the four fields supported by Recommendation and forbade invented pace, heart rate, user profile or diagnoses.
- Added Activity getters/setters through Lombok @Data so the prompt can access fields and RabbitMQ JSON conversion can populate them.

## Verified
- `mvn -B -ntp -pl ai-service -am compile` -> BUILD SUCCESS.
- `git diff --check` passed.
- Full `mvn -B -ntp -pl ai-service -am clean test` stopped in testCompile: GeminiServiceTest expects a three-argument constructor while current GeminiService has one argument. This is independent of the prompt change.

## Left / next
- Align GeminiServiceTest with the current GeminiService constructor/HTTP contract before claiming a full green suite.
- The prompt assumes Activity.duration is measured in minutes; the domain model does not encode a unit.
- For guaranteed JSON syntax, configure Gemini structured output and validate the result before persistence.
