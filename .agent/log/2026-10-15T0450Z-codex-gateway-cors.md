---
agent: "gpt-6"
session: "gateway-cors"
started: "2026-10-15T0445Z"
ended: "2026-10-15T0450Z"
scope: "api-gateway/src/main/java/com/fitness/api_gateway/infrastructure/config/SecurityConfig.java, api-gateway/src/test/java/com/fitness/api_gateway/infrastructure/security/GatewayCorsTest.java, .agent/BOARD.md"
status: "done"
skills: ""
---

## Task
Diagnose and fix the localhost:5173 browser CORS preflight rejection at the API gateway.

## Did
- Confirmed CorsConfigurationSource was a plain method lacking @Bean and was not connected to the security chain. Added @Bean and explicitly injected/wired the source into ServerHttpSecurity.cors.
- Preserved the allowed origin, methods, headers, credentials setting and existing JWT authentication requirement.
- Added four HTTP regression cases using a random-port gateway: preflight for both the screenshot path and actual activities path, rejection of an unconfigured origin, and an actual unauthenticated POST with visible CORS headers.
- Confirmed the screenshot also contains a separate URL mismatch: frontend /api/activity versus gateway/controller /api/activities. Did not change existing API routes.

## Verified
- Live curl OPTIONS http://localhost:8080/api/activity with Origin localhost:5173 and requested POST/authorization/content-type returned 401 without Access-Control-Allow-Origin before the fix.
- Before fix: mvn -B -ntp -pl api-gateway -am '-Dtest=GatewayCorsTest' '-Dsurefire.failIfNoSpecifiedTests=false' test -> four assertion failures reproducing the missing CORS behavior. An earlier invocation without quoting the dotted property failed PowerShell argument parsing before executing tests.
- After fix: mvn -B -ntp -pl api-gateway -am clean test -> BUILD SUCCESS, 7 tests, zero failures/errors/skips. Four new HTTP cases and three existing Keycloak synchronization filter tests passed.
- Allowed preflights return 200 with Access-Control-Allow-Origin/Methods/Headers and credentials; disallowed origin returns 403; actual POST without a token remains 401 and includes Access-Control-Allow-Origin. No user synchronization or JWT decoder interactions during these cases.
- git diff --check passed. Logs retained in ignored .agent/tmp/gateway-cors-before.log and gateway-cors-after.log.
- Checked Spring Security's official reactive CORS integration documentation: https://docs.spring.io/spring-security/reference/reactive/integrations/cors.html.

## Left / next
- Running gateway on port 8080 needs restart to load the changed security configuration. Verification after the fix used the isolated random-port test server; no IDE process was stopped or restarted.
- Frontend request should target POST /api/activities and supply its Keycloak bearer token. No frontend source was modified.
- No commit, push or branch operation performed during this fix. Existing uncommitted work remains preserved.
