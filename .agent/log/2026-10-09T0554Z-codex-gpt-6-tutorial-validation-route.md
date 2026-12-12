# Tutorial-style Keycloak validation route

## Status
Done.

## Changes
- Removed `GET /api/users/identity/{keycloakId}/validate` from `KeycloakUserSyncController`.
- Removed its dedicated validation method from `KeycloakUserSyncService` and its security matcher/test.
- Changed the Gateway WebClient back to `GET /api/users/{userId}/validate`, passing the Keycloak JWT `sub` as the path value.
- Preserved the project's `ApiResponse<Boolean>` contract and the authenticated `POST /api/users/sync` endpoint.

## Verification
- `mvn -B -ntp -pl user-service,api-gateway -am test`
- Result: BUILD SUCCESS; user-service 23/23 and api-gateway 3/3 tests passed.
- Repository search found no remaining `/api/users/identity` references.
- `git diff --check` passed.

## Runtime handoff
Restart user-service and api-gateway. Swagger will then show the original `/api/users/{userId}/validate` endpoint and only `/api/users/sync` under the Keycloak sync controller.
