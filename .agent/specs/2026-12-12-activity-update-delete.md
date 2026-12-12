# Activity Update, Delete & Async Recommendation Cleanup

- **Status:** `Locked`
- **Date:** `2026-12-12`
- **Branch:** `feat/activity-update-delete`
- **Target Modules:** `activity-service`, `ai-service`, `configserver`

## 1. Business Goal & Problem

- **Problem:** Users can currently only log and read activities (`POST` / `GET`), with no way to correct mistaken duration/calories/type or delete an unwanted workout. Deleting an activity also needs to clean up orphaned AI `Recommendation` documents asynchronously.
- **Goal / Value:** Provide full single-resource `PUT` and `DELETE` endpoints on `activity-service` with strict `X-User-ID` ownership checks, Bean Validation, and event-driven cleanup in `ai-service` via RabbitMQ.

## 2. User Stories

- As an authenticated user, I want to edit an existing activity I logged so that my workout duration, calories, type, start time, and metrics stay accurate.
- As an authenticated user, I want to delete an activity I logged so that both the activity and its AI recommendations are removed cleanly.

## 3. Scope

### In-Scope (MVP)
- `PUT /api/activities/{activityId}` returning `200 OK` with `ApiResponse<ActivityResponse>` (`400` on validation/header error, `403` on ownership mismatch, `404` if missing).
- `DELETE /api/activities/{activityId}` returning `200 OK` with `ApiResponse<Void>` (`400` on header error, `403` on ownership mismatch, `404` if missing).
- Publish `ActivityDeletedEvent(activityId, userId)` to RabbitMQ (`fitness-exchange`, routing key `activity.deleted`, durable queue `activity-deleted-queue`).
- Consume `ActivityDeletedEvent` in `ai-service` and delete all matching `Recommendation` documents via `deleteByActivityId(activityId)`.

### Out-of-Scope (Not in this iteration)
- Activity pagination/filtering/export CSV (separate Day 2 branches).
- Re-triggering AI generation when an activity is updated (reserved for Day 8 regenerate/AI upgrades).

## 4. Business Rules & Edge Cases

1. **Ownership & Headers:** Both `PUT` and `DELETE` require non-blank `X-User-ID` (`400` if missing/blank). If the activity does not exist -> `404`. If `X-User-ID` != `activity.userId` -> `403` (`Access denied to activity`).
2. **Validation & Immutability on `PUT`:** `ActivityUpdateRequest` validates `type` (`@NotNull`), `duration` (`@NotNull @Positive`), and `caloriesBurned` (`@NotNull @PositiveOrZero`), with optional `startTime` and `additionalMetrics`, and no `id` or `userId` fields. `id`, `userId`, and `createdAt` remain immutable; `updatedAt` is refreshed.
3. **Broker Resilience on `DELETE`:** If publishing `ActivityDeletedEvent` throws an exception after deleting the activity in MongoDB, log a warning and still return `200 OK` with `ApiResponse.success("Activity deleted successfully", null)`.
4. **Consumer Safety (`ai-service`):** If `ActivityDeletedEvent` is `null` or `activityId` is `null`/blank, log a warning and return without calling `RecommendationRepository`.

## 5. High-Level System Impact

- **API / DTO Contract:** `ActivityUpdateRequest`, `ActivityDeletedEvent`, `ActivityController`, `ActivityInterface`, `ActivityService`, `ActivityMapper`.
- **Database / Storage:** `RecommendationRepository.deleteByActivityId(String activityId)` in `ai-service`.
- **Events / Integration / Gateway:** `RabbitMqConfig` in `activity-service` & `ai-service`, `ActivityMessageListener` in `ai-service`, `configserver/src/main/resources/config/{activity-service,ai-service}.yaml`.

## 6. Acceptance Criteria

- [ ] **AC-1:** Given an existing activity owned by `user-1` and valid `ActivityUpdateRequest`, `PUT /api/activities/{id}` updates mutable fields, preserves `id`/`userId`/`createdAt`, refreshes `updatedAt`, and returns `200` `ApiResponse<ActivityResponse>`.
- [ ] **AC-2:** Given invalid `ActivityUpdateRequest` or missing/blank `X-User-ID`, `PUT` returns `400` `ApiResponse.error(...)`.
- [ ] **AC-3:** Given `X-User-ID` of `user-2` on `user-1`'s activity, `PUT` and `DELETE` return `403`; given unknown `activityId`, both return `404`.
- [ ] **AC-4:** Given an existing activity owned by `user-1`, `DELETE /api/activities/{id}` deletes the activity, attempts to publish `ActivityDeletedEvent(activityId, userId)` to `activity.deleted` (never failing HTTP `200` if broker throws), and returns `200` `ApiResponse<Void>`.
- [ ] **AC-5:** Given `ActivityDeletedEvent` on `activity-deleted-queue`, `ai-service` deletes matching recommendations by `activityId`, while ignoring null/blank `activityId` safely.
- [ ] **AC-6:** Full 7-module `mvn -o -B -ntp clean test` passes with 0 failures/errors and independent `pro` Verifier approval.

## 7. `feature-flow` Handoff

> Chạy `feature-flow` theo spec `.agent/specs/2026-12-12-activity-update-delete.md` cho module `activity-service`, `ai-service`.
