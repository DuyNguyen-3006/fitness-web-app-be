# Feature Flow Reference (`invoke_subagent`)

## Contents

1. [Subagent Model Routing Summary](#1-subagent-model-routing-summary)
2. [Phase Handoff Contracts](#2-phase-handoff-contracts)
3. [Maven, Git Branching & Cross-Platform Reference (`fitness-web-be`)](#3-maven-git-branching--cross-platform-reference-fitness-web-be)

---

## 1. Subagent Model Routing Summary

| Phase | Mechanism | Model Tier | Workspace | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| Phase 0: Branch | `git checkout -b` | *(coordinator)* | `inherit` | Cut dedicated `feat/<slug>` or `fix/<slug>` from `dev` |
| Phase 1: Scout | `invoke_subagent` (`research`) | `flash_lite` | `inherit` | Read-only discovery across modules, `AGENTS.md`, `BOARD.md`, `.agent/specs/` |
| Phase 2: Plan | Main session or `invoke_subagent` | `pro` | `inherit` | Concrete non-overlapping slices, API contracts, Maven test commands |
| Phase 3: Execute | `invoke_subagent` | `flash` -> `pro` | `inherit` | Implement slice + `src/test/` tests; escalate to `pro` after 1 fail |
| Phase 4: Verify | Separate `invoke_subagent` (`research` / read-only) | `pro` | `inherit` | Independent audit of `git diff`, spec ACs, coverage, and `mvn` tests |

---

## 2. Phase Handoff Contracts

Include these structured details in each `invoke_subagent` prompt/return:

- **Scout (`flash_lite`) returns:** `module`, `relevant_files`, `patterns` (controller/service/DTO/mapper/test), `test_commands`, `risks`.
- **Plan (`pro`) defines:** `affected_modules`, `api_contract_notes` (`ApiResponse<T>`, HTTP statuses), ordered `slices` (`id`, `module`, `files_to_touch`, `instructions`, `verification_command`), and `full_verification_command`.
- **Execute (`flash` / `pro`) returns:** `slice_id`, `status` (`passed | failed | blocked`), `files_changed`, `test_command`, `test_summary`, `error_details`.
- **Verify (`pro`) returns:** `passed` (`true/false`), `compliance_ok` (`true/false`), `coverage_gaps`, `tests_summary`, `issues`.

---

## 3. Maven, Git Branching & Cross-Platform Reference (`fitness-web-be`)

- **Git branching:** Always create a per-function branch from `dev` (`feat/<slug>`, `fix/<slug>`, or `chore/<slug>`) before editing code. Keep automated tests under `src/test/` and commit them alongside production code.
- **Reactor modules (from `pom.xml`):** `common`, `user-service`, `activity-service`, `server-eureka`, `ai-service`, `configserver`, `api-gateway`.
- **Targeted module test:** `mvn -o -B -ntp -pl <module> -am test` (faster than full reactor when only 1–2 modules change).
- **MapStruct rule:** Whenever MapStruct `@Mapper` interfaces or mapped DTO/entity fields change (notably in `activity-service` and `ai-service`), run `mvn -o -B -ntp -pl <module> -am clean test` so `*MapperImpl` classes are regenerated cleanly.
- **Full reactor test:** `mvn -o -B -ntp clean test` (or drop `-o` outside sandbox if an uncached artifact is needed).
- **Shell compatibility:** On Windows PowerShell 5.1, separate commands with `;` and check `$LASTEXITCODE` (no `&&`/`||`). On macOS/Linux (zsh/bash), standard `&&` chaining works normally.
