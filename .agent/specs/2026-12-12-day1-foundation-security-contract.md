# Day 1: Contract Unification, Ownership Security, Bean Validation & Infra Recovery

- **Status:** `Locked`
- **Date:** `2026-12-12`
- **Target Modules:** `activity-service`, `ai-service`, `user-service`, `api-gateway`, `configserver`

## 1. Business Goal & Problem

- **Problem:** `activity-service` and `ai-service` unwrap `ApiResponse<T>` responses (breaking `.agent/AGENTS.md` consistency with `user-service` and `api-gateway`), lack `X-User-ID` ownership checks on single-resource and recommendation lookups, and omit Bean Validation on `ActivityRequest` and name length bounds on `UserRequest`/`UserUpdateRequest`. Additionally, untracked modules and `B-005` (broken RabbitMQ container mount) need clean stabilization before Sprint 1 feature work.
- **Goal / Value:** Establish a uniform `ApiResponse<T>` contract, strict per-user ownership isolation (`403 Forbidden`), input validation (`400 Bad Request`), working RabbitMQ broker (`B-005`), and a clean green `dev` commit across all 7 Maven modules.

## 2. User Stories

- As an authenticated user, I want my activities and AI recommendations protected from access by other users so my fitness data stays private.
- As a frontend/API consumer, I want every service endpoint to return the consistent `ApiResponse<T>` envelope with predictable `201/200/400/403/404` status codes.

## 3. Scope

### In-Scope (MVP)
- Restore `ApiResponse<T>` envelope on all endpoints in `ActivityController` (`POST` returns `201 Created`) and `RecommendationController`.
- Enforce `X-User-ID` ownership on `GET /api/activities/{activityId}`, `GET /api/recommendations/user/{userId}`, and `GET /api/recommendations/activity/{activityId}` (`403 Forbidden` on mismatch, `400 Bad Request` on missing/blank `X-User-ID`).
- Add Bean Validation to `ActivityRequest` (`type`, `duration`, `caloriesBurned`) and max-length bounds (`max = 100`) on `UserRequest` / `UserUpdateRequest` names, plus `MissingRequestHeaderException` handlers.
- Recreate RabbitMQ container from `activity-service/docker-compose.yml` (`B-005`) without removing `activity-service_rabbitmq_data`.
- Verify full 7-module Maven `clean test`, update `.agent/BOARD.md`, and commit untracked modules + Day 1 changes to local `dev` (no push).

### Out-of-Scope (Not in this iteration)
- Activity `PUT`/`DELETE`/pagination/stats endpoints (Day 2–3).
- `ai-service` structured `improvements`/`suggestions` parser refactor or `regenerate` API (Day 8).
- Companion FE repository code edits (FE repo is outside this workspace; contract change is documented for FE sync).

## 4. Business Rules & Edge Cases

1. **Contract Envelope:** All endpoints in `ActivityController` and `RecommendationController` return `ResponseEntity<ApiResponse<T>>`; `POST /api/activities` returns HTTP `201 Created` on success and `400 Bad Request` on user-validation error.
2. **Ownership Rule:**
   - `GET /api/activities/{activityId}` requires `X-User-ID` matching `activity.userId`; mismatch returns HTTP `403` with `ApiResponse.error("Access denied to activity")`.
   - `GET /api/recommendations/user/{userId}` requires `X-User-ID` matching path `{userId}`; mismatch returns HTTP `403`.
   - `GET /api/recommendations/activity/{activityId}` loads the recommendation (`404` if absent) then checks `X-User-ID` matching `recommendation.userId`; mismatch returns HTTP `403`.
3. **Header & Validation Edge Cases:**
   - Missing `X-User-ID` header or blank `X-User-ID` returns HTTP `400` with `ApiResponse.error(...)`.
   - `ActivityRequest.userId` is populated by `ActivityController` from `X-User-ID`, so `userId` is NOT annotated `@NotBlank` on the request DTO.
   - `duration > 0`, `caloriesBurned >= 0`, `type != null` are enforced via `@Valid`.

## 5. High-Level System Impact

- **API / DTO Contract:** `ActivityController`, `ActivityExceptionHandler`, `ActivityRequest`, `RecommendationController`, `RecommendationExceptionHandler`, `UserRequest`, `UserUpdateRequest`, `UserExceptionHandler`.
- **Database / Storage:** None.
- **Events / Integration / Gateway:** Recreates `fitness-activity-rabbitmq` container from current repo `activity-service/docker-compose.yml`.

## 6. Acceptance Criteria

- [ ] **AC-1:** Given a valid `ActivityRequest` and `X-User-ID`, when `POST /api/activities` succeeds, then HTTP `201` with `ApiResponse<ActivityResponse>` (`success=true`, `data.id`) is returned.
- [ ] **AC-2:** Given invalid `ActivityRequest` fields (`duration <= 0`, `caloriesBurned < 0`, or null `type`) or missing/blank `X-User-ID`, then HTTP `400` with `ApiResponse.error(...)` is returned.
- [ ] **AC-3:** Given user B's `X-User-ID` requesting user A's activity or recommendations, then HTTP `403` with `ApiResponse.error(...)` is returned.
- [ ] **AC-4:** Given `mvn clean test` at repository root, all 7 Maven modules build and pass 100% of unit/controller tests.

## 7. `feature-flow` Handoff

> Chạy `feature-flow` theo spec `.agent/specs/2026-12-12-day1-foundation-security-contract.md` cho module `activity-service`, `ai-service`, `user-service`.
