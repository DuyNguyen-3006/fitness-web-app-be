# <Feature Title>

- **Status:** `Locked`
- **Date:** `<YYYY-MM-DD>`
- **Target Modules:** `<e.g., activity-service, api-gateway>`

## 1. Business Goal & Problem

- **Problem:** `<What user or product gap this solves>`
- **Goal / Value:** `<Measurable user or business outcome>`

## 2. User Stories

- As a `<role>`, I want `<capability>` so that `<benefit>`.

## 3. Scope

### In-Scope (MVP)
- `<Concrete deliverable 1>`
- `<Concrete deliverable 2>`

### Out-of-Scope (Not in this iteration)
- `<Explicitly deferred item 1>`

## 4. Business Rules & Edge Cases

1. **Rule 1:** `<Validation, calculation, ownership, state transition, or permission rule>`
2. **Edge Case / Error Handling:** `<Empty state, duplicate input, unauthorized access, upstream failure, etc.>`

## 5. High-Level System Impact

- **API / DTO Contract:** `<Endpoints, HTTP methods/statuses, request/response fields; honor ApiResponse<T> per .agent/AGENTS.md>`
- **Database / Storage:** `<PostgreSQL / MongoDB collections, indexes, or schema changes>`
- **Events / Integration / Gateway:** `<RabbitMQ events, Gemini AI prompts, Eureka/Gateway routes or auth forwarding>`

## 6. Acceptance Criteria

- [ ] **AC-1:** Given `<context>`, when `<action>`, then `<expected outcome and HTTP/status>`.
- [ ] **AC-2:** Given `<edge/error case>`, when `<action>`, then `<expected error handling>`.

## 7. `feature-flow` Handoff

To implement this locked spec autonomously:

> Chạy `feature-flow` theo spec `.agent/specs/<YYYY-MM-DD>-<slug>.md` cho module `<modules>`.
