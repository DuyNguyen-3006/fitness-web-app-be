---
name: feature-flow
description: >-
  Standardized autonomous multi-agent workflow for implementing new features in
  fitness-web-be with per-function Git branching, automatic model tier routing
  (flash_lite, flash, pro), independent pro verification, and locked BA spec
  integration. Use when the user asks to "làm feature mới", "thêm tính năng",
  "implement feature", "new feature", "feature-flow", "triển khai spec", or
  "chạy quy trình feature".
---

# Feature Flow (Autonomous Multi-Agent Delivery)

**Iron Law:** Never code directly on `dev`/`main` and never bundle multiple roadmap tasks into one branch (strictly **1 task = 1 branch** `feat/<task-slug>`, `fix/<task-slug>`, or `chore/<task-slug>` cut from `dev`); never edit code before scouting and planning; never leave Maven tests failing or delete `src/test/` tests; never let `flash` loop past 1 failed attempt without escalating to `pro`; always finish with an independent read-only `pro` Verifier subagent before merging into `dev` and pushing `origin/dev`.

## Autonomous Policy & Hard Stop Conditions

Run `Branch -> Scout -> Plan -> Execute -> Verify (pro) -> Record & Commit` end-to-end without pausing for plan approval, delegating each phase via `invoke_subagent` with its assigned `Model` tier. Stop and ask the user **only** when hitting one of these conditions:

1. **Destructive actions:** Deleting unrelated source/data, dropping database collections/tables, force Git operations (`push --force`, `reset --hard`), or modifying ignored local secret configs (`application.yaml`, `*.env`).
2. **Ambiguous business requirements:** Conflicting or underspecified behavior that cannot be inferred from a locked BA spec (`.agent/specs/*.md`), the codebase, `.agent/AGENTS.md`, or `.agent/BOARD.md`.
3. **External environment blockers:** Required local Docker/RabbitMQ/Mongo/PostgreSQL/network services are down or unreachable when live verification is required.

## Workflow Checklist

- [ ] ⛔ **Phase 0 — Branch (`git checkout -b feat/<task-slug>`)**: Verify clean working tree on `dev` (synced with `origin/dev`) and cut a dedicated branch (`feat/<task-slug>`, `fix/<task-slug>`, or `chore/<task-slug>`) for **one single task**. Never bundle multiple tasks from the same Day into one branch, and never implement directly on `dev` or `main`.
- [ ] ⚠️ **Phase 1 — Scout (`invoke_subagent`, `Model="flash_lite"`, parallel by module when needed)**: If a locked BA spec (`.agent/specs/<spec>.md`) is provided, read it first as the business source of truth. Inspect target modules (`common`, `user-service`, `activity-service`, `ai-service`, `api-gateway`, `configserver`, `server-eureka`), read `.agent/AGENTS.md` and recent `.agent/BOARD.md` entries, and map existing controller/service/DTO/mapper/test patterns. Use CodeGraph first when `.codegraph/` exists.
- [ ] ⛔ **Phase 2 — Plan (`Model="pro"` or high-tier main session)**: Produce concrete file-level implementation slices (strictly disjoint files per slice), API/DTO contracts honoring `.agent/AGENTS.md` (`ApiResponse<T>`), acceptance criteria alignment against the locked spec (if provided), and exact Maven test commands. Stop only if a hard-stop ambiguity exists.
- [ ] ⚠️ **Phase 3 — Execute (`invoke_subagent`, `Model="flash"` -> escalate to `Model="pro"`)**: Execute slices sequentially in `Workspace="inherit"` to avoid ephemeral workspace loss and concurrent Maven `target/` locks. Write/update automated tests under `src/test/` and run targeted module tests after each slice. If `flash` fails after 1 attempt, escalate that slice to `Model="pro"` with the exact error output.
- [ ] ⛔ **Phase 4 — Verify (`invoke_subagent`, `Model="pro"`, Mandatory Independent Verifier)**: Always launch a separate read-only `pro` subagent (distinct from the coding agent) to audit `git diff`, confirm `.agent/AGENTS.md` compliance and locked BA spec ACs, verify test coverage (happy path + edge cases + `400/403/404` error paths, with no deleted `src/test/` files), and re-run Maven tests (`mvn -o -B -ntp -pl <modules> -am clean test` or full `mvn -o -B -ntp clean test`).
- [ ] ⚠️ **Phase 5 — Record, Commit, Merge & Push**: Append 1 concise summary line to `.agent/BOARD.md` under `## Tasks`, commit cleanly on the task branch, fast-forward merge into `dev`, push `dev` to `origin/dev`, and report results to the user before starting the next task. Never move to a new Day until all tasks of the current Day are merged and pushed to `origin/dev`.

Load [workflow-reference.md](references/workflow-reference.md) when you need the exact phase handoff contracts or Maven/cross-platform verification flags.

## Anti-Patterns (Do Not Do)

- Coding directly on `dev` or `main`, or bundling multiple tasks from a Day into one branch instead of cutting 1 branch per task.
- Skipping the independent read-only `pro` Verifier subagent after implementation.
- Deleting automated tests under `src/test/` after tests pass.
- Skipping Phase 1/2 and coding straight on the primary model, or letting `flash` retry the same failing error repeatedly instead of escalating to `pro`.
- Running code-editing `Execute` agents in `Workspace="share"` or `"branch"` without landing changes, or running concurrent Maven builds in the same workspace.
- Editing untracked secret `application.yaml` / `.env` files, or overriding locked business rules in `.agent/specs/*.md` without user confirmation.

## Pre-Delivery Checklist

- [ ] Work was implemented on a dedicated per-task branch (`feat/*`, `fix/*`, or `chore/*`) created from `dev`, merged cleanly into `dev` after verification, and pushed to `origin/dev`.
- [ ] Independent `pro` Verifier confirmed `git diff`, test coverage (happy + edge + `400/403/404`), `.agent/AGENTS.md` compliance, and passing `mvn` tests after the final edit.
- [ ] Automated tests in `src/test/` are preserved and committed alongside production code.
- [ ] `.agent/BOARD.md` (`## Tasks`) is updated with observed results only, and `git status` shows a clean branch.
