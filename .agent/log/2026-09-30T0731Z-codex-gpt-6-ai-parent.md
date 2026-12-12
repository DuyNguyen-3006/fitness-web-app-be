# Attach ai-service to parent Maven reactor

- Scope: root `pom.xml` and user-created `ai-service/pom.xml`.
- Root cause: ai-service declared `spring-boot-starter-parent` rather than `fitness-web`, and the root POM omitted `ai-service` from its modules.
- Change: set ai-service's parent to `com.fitness:fitness-web:0.0.1-SNAPSHOT` with `../pom.xml`, and add the module to the root reactor.
- Verification: `mvn -pl ai-service -am validate` lists fitness-web then ai-service and succeeds; `mvn -q -pl ai-service -am -DskipTests compile` succeeds; `git diff --check` succeeds.
- Handoff: ai-service remains user-created and untracked in Git. IntelliJ needs Maven Reload; unlink a stale standalone ai-service import if it remains after reload.
