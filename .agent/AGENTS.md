# Repository instructions

## CodeGraph

When `.codegraph/` exists at the repository root, use CodeGraph before grep/find or reading source to locate and understand code. Use its MCP tools when available, or `codegraph explore` and `codegraph node` from the shell. Do not create an index unless the user requests one.

## API responses

- Every application-defined JSON API in every service must return `com.fitness.common.api.ApiResponse<T>` as its response body. Add the `common` module dependency to a new service before implementing its APIs.
- Application service interfaces and implementations should return `ApiResponse<T>`, matching `user-service`. Controllers may use `ResponseEntity<ApiResponse<T>>` to set HTTP status and must pass through the service response without wrapping it again.
- Use `ApiResponse.success(...)` or `ApiResponse.ok()` for success and `ApiResponse.error(...)` for handled failures. Keep meaningful HTTP status codes (for example, 201 for creation and 4xx/5xx for errors); never report an error as HTTP 200.
- List endpoints use `ApiResponse<List<T>>`; an empty list is a successful response with `data: []`. Do not return JPA/Mongo entities directly from public endpoints.
- Apply the same envelope to application-defined error responses. Framework-owned resources such as Swagger UI and OpenAPI documents retain their required formats.

## Model Routing & Multi-Agent Policy

- The repository owner explicitly authorizes the primary agent to select and assign subagent and workflow model tiers (`flash_lite`, `flash`, `pro`) automatically without asking for confirmation or waiting for manual model switching, overriding the default `inherit`-only restriction.
- Default model tier routing:
  - `flash_lite`: read-only codebase scouting, listing/reading/summarizing files, checking `.agent/BOARD.md`, `.agent/specs/`, and `.agent/log/`, and high-fan-out read tasks.
  - `flash`: well-scoped implementation slices from a concrete plan, unit tests, boilerplate, and initial build/checklist verification.
  - `pro` (or `inherit` when the main session already runs on a high-tier model): BA ideation and business spec planning, feature/architecture planning, cross-service contract design, complex debugging, security/deep review, and automatic escalation whenever `flash` fails a build/test check after 1 attempt.
- When the user explicitly invokes `/swarm`, the coordinator is authorized to check `swarm{action:"models"}`, pin lighter models for read/test workers, and switch models via `swarm{action:"model"}` upon quota or capacity exhaustion (while keeping existing worker conversations intact).
- Standard workflows:
  - Ideation, business discovery, and locking specs: `.agents/skills/ba-planner/SKILL.md` (writes locked specs to `.agent/specs/`).
  - Autonomous technical delivery: `.agents/skills/feature-flow/SKILL.md` (consumes a locked spec from `.agent/specs/` or a direct feature request).

## Git Branching & Independent Verification Policy

- **Branching (1 task = 1 branch):** Never code new features or fixes directly on `dev` or `main`, and never bundle multiple roadmap tasks from the same Day into a single branch/commit. Before editing code for a task, create a dedicated branch from `dev` using `feat/<task-slug>`, `fix/<task-slug>`, or `chore/<task-slug>`.
- **Task completion, merge & push gate:** Once a task passes automated Maven tests and the mandatory independent `pro` Verifier audit (`passed: true`), commit cleanly on the task branch, fast-forward merge into `dev`, push `dev` to `origin/dev`, and report results to the user before starting the next task. Never move to a new Day until all tasks of the current Day are completed, merged into `dev`, and pushed to `origin/dev`.
- **Keep automated tests:** Never delete automated tests under `src/test/`; keep and commit them alongside production code. Only remove temporary scratch scripts or debug artifacts (for example under `.agent/tmp/`).
- **Mandatory independent `pro` Verifier:** Every completed feature/fix must be verified by a separate read-only `Verify` subagent (`Model="pro"`) — separate from the agent that wrote the code — checking `git diff` against spec Acceptance Criteria and `.agent/AGENTS.md`, checking test coverage (happy path + edge cases + `400/403/404` error paths), and running `mvn` tests to confirm 0 failures/errors.
