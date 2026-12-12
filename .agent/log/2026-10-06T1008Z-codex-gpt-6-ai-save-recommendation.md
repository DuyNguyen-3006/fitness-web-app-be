---
agent: "gpt-6-astra"
started: "2026-10-06T1005Z"
ended: "2026-10-06T1008Z"
scope: "ai-service/pom.xml; ai-service/src/main/java/com/fitness/ai_service/application/mapper/RecommendationMapper.java; ai-service/src/main/java/com/fitness/ai_service/application/services/ActivityMessageListener.java; ai-service/src/test/java/com/fitness/ai_service/application/services/ActivityMessageListenerTest.java; ai-service/src/test/java/com/fitness/ai_service/application/services/ActivityAiServiceTest.java"
status: "done"
skills: "godkit; godkit-handoff; godkit-lazy"
---

## Task
Create a mapper and persist the generated recommendation in the Rabbit listener after successful AI generation.

## Did
- Added MapStruct 1.6.3 and Lombok binding annotation processors to ai-service, following the sibling services.
- Added RecommendationMapper to convert GeneratedRecommendationResponse into Recommendation, leaving Mongo id unset and token count out of persistence.
- Listener now saves the mapped Recommendation after the success/data guard and logs the saved id, recommendation, and token count. Mongo save exceptions propagate to the Rabbit listener container.
- Updated listener tests for successful save, no save on error, and save exception propagation. Updated a stale AI service test to match its existing default-recommendation fallback behavior.

## Verified
- `mvn -o -B -ntp -pl ai-service -am clean test`: 16 tests, 0 failures/errors, BUILD SUCCESS.
- Generated RecommendationMapperImpl maps activityId, userId, activityType, recommendation, improvements, suggestions, safety, and createdAt; it leaves id null.
- `git diff --check`: passed.

## Left / next
- No live Atlas write was performed. This change verifies the repository save call with a mock and application context startup.
- The existing fallback in ActivityAiService returns success for malformed AI JSON, so the listener will save that default recommendation as well.
- Rabbit redelivery after a successful save can create a duplicate document; no idempotency policy was added in this scope.
