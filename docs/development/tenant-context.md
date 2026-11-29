# Tenant context: Keycloak realm and local seed

This note describes how the local Keycloak realm and the local PostgreSQL data must line up so that the tenant-context decisions in [ADR-0009](../adr/0009-use-organization-membership-as-the-role-source.md) and [ADR-0010](../adr/0010-use-a-validated-organization-header.md) can be implemented. It is a plan for later issues, not a description of current runtime behavior.

> Scope: local development only. Nothing in this note is a production configuration.

## Tenant resolution contract (summary)

- The active organization is selected by `X-Organization-Id` when present, otherwise by the `org_id` claim, otherwise the request is rejected with `403 TENANT_CONTEXT_INVALID`.
- Whichever selector is used, it is validated against an `ACTIVE` membership for the authenticated user.
- The organization role always comes from the membership, not from the token or the realm.
- Missing or inactive membership returns `403 TENANT_ACCESS_DENIED` without disclosing existence.

See the ADRs for the full contract.

## Keycloak realm changes expected in #11

The development realm is imported from `infrastructure/keycloak/realm/`. When the organization module lands, the realm must be adjusted so that identity and organization data are separable:

- Define a fixed, stable admin user with a known `id`/`sub` so local tokens map to the same internal user across restarts.
- Align the user's `org_id` attribute with the seeded local organization, so the claim-default path resolves to a real membership.
- Remove or leave unassigned the six organization realm roles (`OWNER`, `ADMIN`, `PROCUREMENT_MANAGER`, `BUYER`, `APPROVER`, `VIEWER`) for tenant use. They must not grant tenant access. Phase 1 defines no platform realm role: the names may stay defined or be removed later, but they are unassigned and grant no tenant access. Platform roles are a later concern.
- Keep the `org_id` protocol mapper so `org_id` remains the default selection for clients that do not switch.

## Local PostgreSQL seed expected in #11

The local seed must provide fixed identifiers so that Keycloak and PostgreSQL stay aligned:

- A fixed UUID for the seeded `app_user`.
- A fixed UUID for the seeded `organization`.
- A fixed UUID for the seed user's `ACTIVE OWNER` membership in that organization.
- A mapping from the Keycloak `(issuer, sub)` pair to the internal `app_user` id, so membership validation can resolve the authenticated principal.

Use fixed values rather than random ones; drift between the realm and the seed is otherwise hard to detect.

## CORS

`SecurityConfiguration` CORS `allowedHeaders` must include `X-Organization-Id` in #10 so browser preflight requests pass. Add a preflight/CORS test alongside the header validation. `Location` exposure is not needed, because the bootstrap response carries the organization id in the body.

## Keeping Keycloak and PostgreSQL aligned

- Treat the seed's fixed UUIDs and the realm's admin `sub`/`org_id` as one unit; change them together.
- The seeded `app_user` must map the realm `(issuer, sub)` pair.
- Add a drift check that verifies the seeded `app_user` maps the realm `(issuer, sub)`, the seeded organization id equals the realm user's `org_id` attribute, and the seeded membership is `ACTIVE OWNER`.
- Document the expected values so a failing local login or `403` can be traced quickly.

## Reset instructions

To return to a known state:

The order matters. The realm is imported when the Keycloak container starts. The schema and the dev seed run when the application starts (a dev Flyway location), not when Keycloak starts.

```bash
docker compose down -v                  # remove containers and volumes
docker compose up -d --wait             # Keycloak imports the realm on container start
cd backend && ./mvnw spring-boot:run    # Flyway runs schema migrations and the dev seed on startup
```

The database volume is recreated by `down -v`. No separate manual seed step is planned; if a manual seed is chosen later, document the exact command here.

## What #2 changed

Issue #2 is documentation only. It changes no runtime configuration: no realm JSON, no `docker-compose.yml`, no migrations, no Java code. The changes above are inputs to the remaining M4 issues #3–#12.
