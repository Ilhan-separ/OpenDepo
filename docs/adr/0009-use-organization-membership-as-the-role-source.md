# ADR 0009: Use organization membership as the role source

- Status: Accepted
- Date: 2026-11-30

## Context

OpenDepo is a multi-tenant B2B platform. Every organization-owned record is scoped to a tenant, and a user may belong to more than one organization with a different role in each. Authorization therefore has to answer two questions on every tenant-scoped request: which organization is the request acting in, and which role does this user hold inside it.

Phase 1 uses Keycloak as the identity provider (ADR-0007). The development realm currently defines realm roles `OWNER`, `ADMIN`, `PROCUREMENT_MANAGER`, `BUYER`, `APPROVER` and `VIEWER`, and the M3 foundation maps `realm_access.roles` to `ROLE_*` authorities. Realm roles are global to a realm: they describe a user, not a user's role inside a specific organization. They cannot express different roles per organization, and changing a role requires writing to Keycloak and waiting for the token to be reissued.

The organization module (M4) introduces persisted `organization` and `organization_membership` records. That membership is the natural, transactionally consistent place to store the per-organization role. The remaining question is which system is authoritative for authorization, and how the role is mapped into Spring Security authorities.

## Decision

`organization_membership.role` is the only source of organization roles.

- A membership with `status = ACTIVE` is required on every tenant-scoped request. A user with no membership, or with only non-`ACTIVE` memberships, in the selected organization has no access.
- Organization roles are mapped to authorities with an `ORG_` prefix:

  | Membership role | Spring Security authority |
  | --- | --- |
  | `OWNER` | `ORG_OWNER` |
  | `ADMIN` | `ORG_ADMIN` |
  | `PROCUREMENT_MANAGER` | `ORG_PROCUREMENT_MANAGER` |
  | `BUYER` | `ORG_BUYER` |
  | `APPROVER` | `ORG_APPROVER` |
  | `VIEWER` | `ORG_VIEWER` |

- Tenant authorization uses `hasAuthority('ORG_...')`. It never uses `hasRole(...)` or `ROLE_*` authorities for organization roles.
- Keycloak realm roles become platform and bootstrap concerns only. The six organization role names must not grant tenant access. No tenant authorization check may read `realm_access.roles`. Phase 1 defines no platform realm role: the six role names must be left unassigned (they may be removed later), and #11 removes the current local `OWNER` assignment from the development realm. They grant no tenant access. Platform roles are a later concern.
- Missing membership and inactive membership both produce `403` with code `TENANT_ACCESS_DENIED`. Errors use the ADR-0008 Problem Details contract; tenant existence is not leaked, per blueprint §12.4 and `AGENTS.md`.
- Role changes and revocation apply on the next request because authorization reads the membership row, not a cached token claim. No token refresh is needed to change or revoke a role.
- The `shared` module (`shared.application`) exposes the port `TenantMembershipVerifier` and the `TenantRole` type. The organization module provides the adapter that reads `organization_membership`. The adapter maps the organization's `OrganizationRole` to the shared `TenantRole` and has a mapping test; `shared` must not import organization types. Other modules depend on the port, never on the organization module's persistence.
- The last-active-`OWNER` invariant stays in the organization layer, where membership changes are made. It is not enforced by the verifier port or by consumers.

## Consequences

### Positive

- Per-organization roles are modeled where they belong: in the organization's own data.
- Authorization reads a single, transactionally consistent source, so role changes and removal take effect on the next request without token refresh.
- No dual write between Keycloak and PostgreSQL for organization roles, so the two cannot drift.
- The `TenantMembershipVerifier` port keeps the organization module boundary intact and gives other modules a small, testable seam.
- Missing versus inactive membership is not disclosed, consistent with the error contract.

### Negative

- Every tenant-scoped request performs at least one membership lookup; this is a deliberate per-request cost.
- Keycloak realm roles and organization membership now mean different things, which must be documented and kept distinct.
- Bootstrap and platform operations need a clear, separate authorization story from tenant operations.

### Security

- Authorization fails closed: no `ACTIVE` membership means `403`.
- The organization role cannot be inferred from a token claim, so a compromised or stale token cannot carry an outdated organization role.
- Error responses do not leak tenant or membership existence.

### Performance

- One membership lookup per tenant-scoped request is acceptable in Phase 1. Caching can be added later behind the port if measurements justify it, without changing the authorization contract.

### Migration

- There is no production data yet. The M4 implementation adds the `organization` and `organization_membership` tables and the `TenantMembershipVerifier` adapter.
- Existing M3 endpoints that relied on the `org_id` claim and `ROLE_*` authorities must move to membership validation before tenant-owned business endpoints are added.
- `/api/v1/me`: `CurrentUserController` filters `ROLE_` authorities and would return an empty role set once roles are `ORG_*`. #10 must project the membership role (or the `ORG_*` authority stripped of its prefix) while keeping the `roles` response as role names, and update `SecurityIntegrationTests`.
- `SecurityTestEndpoints` currently uses `hasRole('OWNER')`. #10 and #12 must migrate it to `ORG_*` and add an architecture/convention check that tenant authorization does not use `hasRole`/`ROLE_*`.

## Alternatives considered

- **Keycloak authoritative for organization roles:** rejected. It would require dual writes between Keycloak and PostgreSQL for every role change, would still need a database lookup to scope roles to an organization, and would force a token refresh before a change takes effect. Roles would also become stale in issued tokens.
- **Hybrid: token carries a role hint, database is authoritative:** rejected for Phase 1. It introduces two authorization models that must be kept consistent and adds no benefit while the database lookup is required anyway.
- **Realm roles only:** rejected. Realm roles cannot express a different role per organization for the same user, which multi-tenancy requires.

## References

- [Phase 1 blueprint, §12.2–12.3](../architecture/blueprint.md)
- [ADR-0007: Use Keycloak for identity and access management](0007-use-keycloak-for-identity.md)
- [ADR-0008: Use RFC 9457 Problem Details for API errors](0008-use-rfc-9457-problem-details.md)
- [Agent and contributor guide](../../AGENTS.md)
