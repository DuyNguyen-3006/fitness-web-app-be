---
agent: "gpt-6-astra"
session: ""
started: "2026-10-01T0500Z"
ended: "2026-10-01T0509Z"
scope: "activity-service/src/test/**, user-service/pom.xml, user-service/src/test/**, .vscode/settings.json, .github/workflows/maven-tests.yml, .agent/BOARD.md"
status: "done"
skills: ""
---

## Task
Find and fix recurring user/activity test failures, and keep them caught in future builds.

## Did
- User-service test context now uses H2 and disables Eureka; unit tests refer to UserMapper interface through MapStruct factory rather than importing generated implementation.
- Activity-service test context now uses test-only Mongo/Rabbit settings and disables Eureka; service test centralizes constructor setup.
- Reproduced full-reactor failure: ECJ/JDT output overwrote Maven-generated ActivityMapperImpl.class and encoded unresolved compilation errors, despite correct generated Java source.
- Disabled VS Code Java extension auto-build in workspace settings to avoid concurrent writes to Maven target/classes.
- Added GitHub Actions full reactor clean test on push and pull request.

## Verified
- User clean tests: 17/17 pass with H2, no PostgreSQL/Eureka dependency.
- Activity clean tests: 14/14 pass with local DB env cleared.
- First full reactor clean test failed in activity with corrupted ActivityMapperImpl.class; javap showed unqualified Activity types and Spring saw NoClassDefFoundError.
- After disabling VS Code Java auto-build, `mvn -B -ntp clean test` passed across all modules: user 17, activity 14, Eureka 1, AI 5; 37/37 total.
- javap after final build showed ActivityMapperImpl implements ActivityMapper and uses qualified DTO/entity types.

## Left / next
- Reload the VS Code window if its existing Java extension process continues a prior auto-build job; Maven is the build/test runner for this workspace.
- GitHub Actions workflow will run after these changes are committed and pushed.
