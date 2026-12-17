# Fitness Web 2-Week Accelerated Development Roadmap (88 Tasks)

- **Status:** `Approved`
- **Date:** `2026-12-12`
- **Scope:** `fitness-web-be` (Spring Boot 4.1.1 / Spring Cloud 2025.1.3 / Java 21) + Companion Frontend (paired vertical slices)

---

## Sprint 1 (Days 1–3): Foundation Hardening, Full CRUD & Analytics Dashboard *(18 tasks)*

### Day 1 — Git Cleanup, Infra, Contract Unification & Ownership Security *(6 tasks)*
1. Clean working tree and commit untracked modules (`api-gateway`, `ai-service`, `configserver`) to local `dev`.
2. Fix `B-005` (recreate RabbitMQ container from `fitness-web-be`) and verify `B-004` Atlas TLS status.
3. Unify `ApiResponse<T>` across `activity-service` and `ai-service` (superseding `B-007`) and update FE API client.
4. Enforce `X-User-ID` ownership checks across `activity-service` and `ai-service` endpoints.
5. Add Bean Validation (`@Valid`) and consistent `400/403/404` handling for `user-service`, `activity-service`, and `ai-service`.
6. Run full `mvn -B -ntp clean test` + verify JWT flow through `api-gateway`.

### Day 2 — Activity Full CRUD, Filter/Pagination & CSV Export *(6 tasks)*
1. Add `PUT /api/activities/{id}` (update activity + MapStruct + ownership check).
2. Add `DELETE /api/activities/{id}` + publish `activity.deleted` event for `ai-service` cleanup.
3. Upgrade `GET /api/activities` with `page`, `size`, `sort`, `type`, `from`/`to`, and keyword filters.
4. Add MongoDB compound indexes (`userId + startTime`, `userId + type + startTime`).
5. Add `GET /api/activities/export?format=csv` for workout history export.
6. *(FE)* Upgrade Activity History UI: inline edit/delete, type/date filters, pagination, CSV export button.

### Day 3 — Dashboard Analytics, Heatmap, Streak & Personal Records *(6 tasks)*
1. Add `GET /api/activities/stats/summary?period=7d|30d|90d|all`.
2. Add `GET /api/activities/stats/timeseries?granularity=daily|weekly&from=...&to=...`.
3. Add `GET /api/activities/stats/streak` (`currentStreak`, `longestStreak`, `activeDaysThisWeek`, 90-day heatmap).
4. Add `GET /api/activities/stats/personal-records` per `ActivityType`.
5. Write unit/integration tests for empty states, timezone boundaries, and week/month rollovers.
6. *(FE)* Build Dashboard view: KPI cards, trend chart, 90-day heatmap, Streak & Personal Records.

---

## Sprint 2 (Days 4–7): Fitness Profile, Goals/Badges, Templates & Notifications *(23 tasks)*

### Day 4 — Physical Profile & Body Metric Logs (`user-service`) *(6 tasks)*
1. Add `FitnessProfile` (`heightCm`, `weightKg`, `targetWeightKg`, `dateOfBirth`, `gender`, `fitnessLevel`, `primaryGoal`, `weeklyAvailabilityDays`) + BMI/BMR/TDEE calculation.
2. Add `BodyMetricLog` + `POST/GET/DELETE /api/users/me/body-metrics`.
3. Add `GET/PUT /api/users/me/fitness-profile` + internal read endpoint for `ai-service`.
4. Add unit/controller tests for BMI/TDEE and body-metric history.
5. *(FE)* Build Fitness Onboarding flow & Profile editor.
6. *(FE)* Plot weight/body-metric progress chart against `targetWeightKg`.

### Day 5 — Workout Goals & Achievements *(6 tasks)*
1. Design `WorkoutGoal` (weekly/monthly sessions, minutes, calories, or per `ActivityType`).
2. Add `GET/POST/PUT/DELETE /api/goals` + `GET /api/goals/current-progress`.
3. Implement **Achievements / Badges** unlocked automatically on activity save.
4. Add `GET /api/achievements` (unlocked badges + next milestone progress).
5. Test week/month boundary resets and idempotent badge awarding.
6. *(FE)* Display weekly goal progress bars and badge gallery on Dashboard & Profile.

### Day 6 — Workout Templates & Quick-Start Logging *(6 tasks)*
1. Add `WorkoutTemplate` domain in `activity-service`.
2. Seed default system templates (*5K Beginner Run*, *30m HIIT*, *Upper/Lower Strength*, *Morning Yoga*).
3. Add `GET/POST/PUT/DELETE /api/templates` (system vs personal template guards).
4. Add `POST /api/templates/{id}/start-log` to convert a template into an `Activity`.
5. Test authorization rules (prevent editing/deleting system or other users' templates).
6. *(FE)* Build Workout Templates page + **"Quick Log from Template"** action.

### Day 7 — In-App Notifications & Week 1 E2E Checkpoint *(5 tasks)*
1. Design in-app notification store (`AI_RECOMMENDATION_READY`, `GOAL_ACHIEVED`, `BADGE_UNLOCKED`, `STREAK_AT_RISK`).
2. Add RabbitMQ listeners to emit notifications on AI completion and Goal/Badge events.
3. Add `GET /api/notifications`, `PATCH /api/notifications/{id}/read`, `PATCH /api/notifications/read-all`.
4. *(FE)* Header notification bell (unread count + dropdown + mark-read).
5. Run full reactor test + Week 1 E2E checks, update `.agent/BOARD.md`.

---

## Sprint 3 (Days 8–11): AI Coach Upgrades *(24 tasks)*

### Day 8 — AI Reliability (`B-006`), DLQ, Regenerate & Structured Parser *(6 tasks)*
1. Add `status` (`PENDING`/`COMPLETED`/`FAILED`), `errorMessage`, and `tokenCount` to `Recommendation`.
2. Configure RabbitMQ retry + Dead-Letter Queue (DLQ) for `activity.queue`.
3. Parse `improvements` & `suggestions` as structured objects (`area`, `detail`, `priority`) — closing the `.agent/BOARD.md#L83` parser issue.
4. Add `POST /api/recommendations/activity/{activityId}/regenerate` with daily rate guard to resolve `B-006`.
5. Update `GeminiServiceTest` & `ActivityMessageListenerTest` for DLQ, structured parser, and regenerate.
6. *(FE)* Show AI status/error states, **"Regenerate AI Advice"** button, and priority-tagged cards.

### Day 9 — Personalized Gemini Prompts & Feedback *(6 tasks)*
1. Fetch `FitnessProfile` (`user-service`) + last 5 activities (`activity-service`) from `ai-service` via timeout-bounded WebClient.
2. Enrich Gemini prompt with BMI, goal (`LOSE_WEIGHT`/`GAIN_MUSCLE`), overtraining warnings, and progressive overload tips.
3. Implement graceful fallback when upstream services are unavailable.
4. Add `POST /api/recommendations/{id}/feedback` (`helpful`, `note`).
5. Test prompt enrichment, fallback, and feedback persistence.
6. *(FE)* Display personalized goal insights + 👍/👎 feedback controls.

### Day 10 — Weekly AI Coach Summary & Generated 7-Day Plan *(6 tasks)*
1. Add `POST/GET /api/recommendations/weekly-summary` aggregating 7-day workouts, Goal progress, and weight trend.
2. Have Gemini return a structured 7-day plan matching `WorkoutTemplate` JSON schema.
3. Cache weekly summary per `(userId, isoWeek)` in MongoDB.
4. Add API to save an AI-proposed schedule as `WorkoutTemplate`s in `activity-service`.
5. Write unit tests with mocked Gemini for cache hit/miss and plan generation.
6. *(FE)* Build **Weekly AI Coach** page with "Save to My Templates" action.

### Day 11 — Conversational AI Fitness Coach Chat *(6 tasks)*
1. Design `CoachChatSession` & `CoachChatMessage` in `ai-service` (MongoDB, sliding context window).
2. Build context injector summarizing `FitnessProfile`, recent 7-day workouts, and active `WorkoutGoal`.
3. Add `POST /api/coach/chat`, `GET /api/coach/sessions`, `GET /api/coach/sessions/{id}/messages` with per-user rate limiting.
4. Add safety guardrails (no medical diagnosis, prompt-injection hardening).
5. Test chat flows, context truncation, and rate limits.
6. *(FE)* Build **AI Coach Chat** UI with quick-prompt chips.

---

## Sprint 4 (Days 12–14): Auth Upgrade, Hardening, Full-Stack Compose & Release v1.0 *(23 tasks)*

### Day 11B — Auth Upgrade: Mailjet Email Verification, Forgot Password, Redis Cache & Google Login *(6 tasks)*
1. Track secret-free Keycloak realm `fitness-oauth2` config with `verifyEmail: true`, `resetPasswordAllowed: true`, **Mailjet SMTP** (`in-v3.mailjet.com:587` via `.env`), and local **Mailpit** (`:1025` / Web UI `:8025`) fallback for dev.
2. Configure **Google OAuth2 Identity Provider** in Keycloak (`GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` via `.env`, auto-link verified email) and verify JWT sync through `api-gateway` -> `user-service`.
3. Add **Redis** for unverified-account caching & verification-email rate-limiting (TTL pending-registration / `EMAIL_NOT_VERIFIED` login check + resend cooldown so unverified logins show a clear verification prompt without spamming Mailjet quota).
4. Keep email templates out of DB (versioned Keycloak `.ftl` / Git files or Mailjet Template IDs); add `EmailLog` audit persistence (`userId`, `email`, `type`, `status`, `providerMessageId`, `createdAt`) for transactional/notification emails.
5. Write unit/integration tests for unverified-account login prompt, Redis TTL & resend rate-limit, Mailjet adapter mock, and Google JWT user sync.
6. *(FE)* Upgrade Athletic Crimson Auth UI: **"Continue with Google"** (`kc_idp_hint=google`), **"Forgot password?"** link/flow, and **"Verify your email"** banner with resend button & cooldown timer.

### Day 12 — Rate Limiting, Caching, Tracing & Security Hardening *(6 tasks)*
1. Configure `api-gateway` rate limiting (protecting `ai-service` Gemini endpoints).
2. Enable Spring Boot Actuator (`/actuator/health`, `/actuator/metrics`) + `X-Request-Id` correlation across Gateway, Services, and RabbitMQ.
3. Add Caffeine caching for user validation and `FitnessProfile`.
4. Harden CORS, hide stacktraces, verify token refresh/expiry flows.
5. Test Gateway rate limiting and `X-Request-Id` forwarding.
6. *(FE)* Implement token refresh handling, error boundary, and unified error toasts.

### Day 13 — Full-Stack Docker Compose, Seed Data & E2E *(6 tasks)*
1. Create root `docker-compose.yml` for infrastructure, microservices, and Keycloak realm export.
2. Add one-command PowerShell startup/health-check script + 30-day demo seed script.
3. Complete OpenAPI/Swagger annotations aggregated via `api-gateway`.
4. Write E2E smoke/integration suite covering Auth → Profile → CRUD → Stats/Goals → AI Coach.
5. *(FE)* Audit mobile/desktop responsiveness, loading skeletons, and empty states.
6. Audit query performance (eliminate N+1 JPA queries, verify MongoDB indexes).

### Day 14 — Comprehensive Code Review & Release v1.0 *(5 tasks)*
1. Run `code-review-skill` across the 2-week diff (security, SOLID, edge cases).
2. Fix all review findings and close remaining open bugs in `.agent/BOARD.md`.
3. Run full `mvn -B -ntp clean test` (BE) + `npm test` / `npm run build` (FE).
4. Update `README.md` and `.agent/BOARD.md`.
5. Prepare release PR / `v1.0` tag on `dev`.
