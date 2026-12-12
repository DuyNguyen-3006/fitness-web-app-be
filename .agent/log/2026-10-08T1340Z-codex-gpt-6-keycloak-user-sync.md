# Keycloak user synchronization

## Status
Done.

## Scope
- `api-gateway`: validate and synchronize the authenticated Keycloak identity before forwarding requests.
- `user-service`: validate by `keycloakId`, link legacy users by email, or create a local user.
- Config Server: load Gateway routes under the Spring Cloud Gateway WebFlux property namespace.

## Changes
- Added authenticated `/api/users/identity/{keycloakId}/validate` and `/api/users/sync` endpoints returning `ApiResponse`.
- Added `KeycloakUserSyncService` with idempotent lookup by Keycloak subject, email linking, conflict protection, and local user creation.
- Updated the Gateway client and filter to use the JWT bearer token, ignore caller-supplied identity, synchronize on a false validation result, and forward `X-User-Id` from JWT `sub`.
- Kept the legacy validation API compatible with both the local database ID and Keycloak ID.
- Corrected Config Server route binding to `spring.cloud.gateway.server.webflux.routes`.

## Verification
- `mvn -B -ntp -pl user-service,api-gateway -am test`
- Result: BUILD SUCCESS; user-service 23/23 and api-gateway 3/3 tests passed.
- `mvn -B -ntp -pl configserver -am test`
- Result: BUILD SUCCESS; Config Server 2/2 tests passed.
- `git diff --check` passed.

## Runtime handoff
Restart Config Server, user-service, and api-gateway so the running IntelliJ processes load the new classes and route configuration. A fresh non-expired Keycloak access token is required for a live Swagger request.
