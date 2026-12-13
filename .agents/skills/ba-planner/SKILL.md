---
name: ba-planner
description: >-
  Interactive Business Analyst (BA) Planner for fitness-web-be that collaborates
  with the user to brainstorm product ideas, clarify business rules and edge
  cases, lock a structured business spec in .agent/specs/, and hand off cleanly
  to feature-flow. Use when the user asks for "ba planner", "lên ý tưởng",
  "chốt business", "phân tích nghiệp vụ", "business analyst", "viết spec",
  "brainstorm feature", "đề xuất tính năng", or "product discovery".
---

# BA Planner (Ideation & Business Spec Discovery)

**Iron Law:** Never edit application source code during `ba-planner`, and never lock a business spec before confirming core business rules, MVP scope, and acceptance criteria with the user.

## Model Routing

- **Phase 1 — Context Scout (`flash_lite`, read-only via `invoke_subagent`)**: Inspect existing endpoints, entities, events, and capabilities in `user-service`, `activity-service`, `ai-service`, `api-gateway`, `common`, `.agent/BOARD.md`, and any existing `.agent/specs/` files so proposals build on real system capabilities rather than duplicating or conflicting with existing flows.
- **Phase 2 & 3 — Ideation, Discovery & Spec Locking (`pro` / main session)**: Run collaboratively in the main conversation with the user.

## Workflow Checklist

- [ ] ⚠️ **Phase 1 — Context Scout (`flash_lite`)**: Launch one read-only `invoke_subagent` with `Model="flash_lite"` to summarize current domain entities, APIs, RabbitMQ/AI flows, auth boundaries, `.agent/BOARD.md` constraints, and existing `.agent/specs/*.md`.
- [ ] ⚠️ **Phase 2 — Interactive Ideation & Discovery (`pro`)**:
  - **Branch A (User wants new feature ideas):** Propose **3–5** concrete, high-value ideas tailored to this fitness platform. For each idea, state: *(1) User value*, *(2) Touched services*, *(3) Complexity (`S / M / L`)*, and *(4) Why it fits next*. Let the user pick, reject, or combine.
  - **Branch B (User already has a rough idea):** Refine it collaboratively by clarifying target user, core flow, `In-Scope MVP` vs `Out-of-Scope`, key business rules, edge cases, and non-functional constraints (auth/privacy, rate limits, async events).
  - Ask in concise batches (**2–4 focused questions** per turn; use `ask_question` when multiple-choice options speed up alignment—never dump a giant questionnaire).
- [ ] ⛔ **Phase 3 — Confirm & Lock Spec (`pro`)**:
  - Present a tight summary of the agreed business rules, MVP scope, and acceptance criteria, and ask the user to confirm ("chốt").
  - Only after user confirmation, write the locked spec to `.agent/specs/<YYYY-MM-DD>-<slug>.md` following [spec-template.md](assets/spec-template.md).
  - End with a ready-to-run `feature-flow` handoff snippet referencing the saved `spec_path`. Do **not** start coding unless the user explicitly instructs to implement now.

## Anti-Patterns (Do Not Do)

- Jumping into Java/YAML edits or `feature-flow` implementation while the user is still exploring business scope.
- Writing vague user stories without concrete business rules, error/boundary cases, or testable `Given / When / Then` criteria.
- Proposing features that ignore existing Keycloak auth (`X-User-Id`), RabbitMQ async flows, or `ApiResponse<T>` rules in `.agent/AGENTS.md`.
- Asking 10+ questions in a single wall of text instead of iterating in short 2–4 question turns.

## Pre-Delivery Checklist

- [ ] Existing system capabilities and `.agent/BOARD.md` were scouted (`flash_lite`) before proposing or locking scope.
- [ ] User explicitly confirmed ("chốt") the core business rules, MVP scope, and acceptance criteria.
- [ ] Locked spec is saved at `.agent/specs/<YYYY-MM-DD>-<slug>.md` using all sections from `assets/spec-template.md`.
- [ ] Output ends with a clean `feature-flow` handoff prompt (`spec_path` + target modules).
