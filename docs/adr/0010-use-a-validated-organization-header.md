# ADR 0010: Use a validated organization header for active-organization selection

- Status: Accepted
- Date: 2026-11-30

## Context

ADR-0007 carries the active tenant in the `org_id` token claim. That works while a user belongs to a single organization or never switches. It breaks down when a user belongs to several organizations: a Keycloak-minted token fixes `org_id` at issuance, so switching either requires a new token (token refresh or a Keycloak Admin API write) or a different selection mechanism.

OpenDepo's backend is stateless in Phase 1 and has no server-side session store or Redis. ADR-0009 makes `organization_membership` the authoritative source of organization roles and requires an `ACTIVE` membership on every tenant-scoped request. The active-organization selector must fit that model: cheap, stateless, and validated against membership.

## Decision

The active organization is chosen per request from a validated selector. The validated per-request header option (option C in issue #2) is accepted.

### Selector precedence

1. The `X-Organization-Id` request header, when present.
2. The `org_id` claim, when the header is absent.
3. Otherwise, reject tenant-scoped requests with `403 TENANT_CONTEXT_INVALID`.

### Validation

- Both the header and the claim are selectors, not grants. The resolved selector is validated against an `ACTIVE` membership for the authenticated user; the `org_id` claim is consulted only when the header is absent. The role always comes from that membership (ADR-0009).
- When both are present, the header wins.
- The claim remains the principal's default organization for clients that do not switch.

### No server-side state

- No server-side active-organization state, no session, no Keycloak Admin API call and no token refresh.
- The backend derives the tenant context and authorities from the selector plus the membership on each request.

### Bootstrap

- `POST /api/v1/organizations` is authenticated but tenant-independent. It ignores both selectors.
- It creates the organization and the creator's first `ACTIVE OWNER` membership in one transaction. This is a deliberate, documented exception to the one-transaction-per-aggregate rule: an organization must never exist without an owner. It is the only such exception; later membership changes use separate transactions.
- It returns `201 Created` with the organization id in the response body. It does not set a `Location` header, because no resolvable representation endpoint exists yet and tenant ids do not belong in paths. A representation endpoint is a future addition if needed.
- A duplicate slug returns `409 Conflict`. A failure leaves no partial data.
- The client uses the returned id as its first `X-Organization-Id` value; the backend revalidates membership on the next request.

### Switching

- The client sends the target id in `X-Organization-Id`. The backend revalidates membership and derives the role from that membership. No Keycloak write occurs.

### Errors

- Missing or malformed selector on a tenant endpoint: `403 TENANT_CONTEXT_INVALID`.
- No membership or inactive membership: `403 TENANT_ACCESS_DENIED` (per ADR-0009, this does not disclose existence).
- Unauthenticated request: `401`.
- Duplicate slug on creation: `409`. Slugs are unique, non-secret identifiers; the `409` reveals only that the slug is taken. This is accepted as an enumeration trade-off and is not a tenant-access error.

Errors use the RFC 9457 Problem Details contract (ADR-0008).

## Request flow

1. **Authenticate.** Validate the JWT. An unauthenticated request returns `401`.
2. **Resolve selector.** Use `X-Organization-Id` if present, otherwise the `org_id` claim. If neither is present or the value is malformed, return `403 TENANT_CONTEXT_INVALID` for tenant-scoped endpoints.
3. **Validate membership.** Look up an `ACTIVE` membership for the authenticated user in the selected organization through `TenantMembershipVerifier`. If none exists, return `403 TENANT_ACCESS_DENIED`.
4. **Set context and authorities.** Store the resolved tenant context for the request and map the membership role to `ORG_*` authorities. Proceed with the use case.

## Relationship to ADR-0007 and the blueprint

This ADR refines the `org_id` bullet of ADR-0007: `org_id` is still the principal default, but it is a selector that must be validated rather than the sole tenant source. The Keycloak decision in ADR-0007 is unchanged, so ADR-0007 is not superseded.

This ADR also supersedes the earlier §12.2 wording that "the active organization is carried in the authenticated token". The token carries a default; the active organization is resolved per request and validated against membership.

## Consequences

### Positive

- Stateless organization switching without Keycloak writes, token refresh or session storage.
- One consistent validation path for both the header and the claim.
- Bootstrap can create the first organization before any tenant context exists.
- The backend has no cross-system compensation logic for failed Keycloak updates.

### Negative

- Clients must send the header to act in a non-default organization. The claim alone remains the default.
- Every tenant-scoped request performs a membership lookup.
- There is no discovery endpoint yet; clients rely on the ids they already know.

### Security

- Header tampering is mitigated because the header is validated against an `ACTIVE` membership; an unknown or unauthorized id yields `403`, not access.
- Because the header wins over the claim, a client that forgets to send it falls back to the claim's organization. That default is validated too, but it may differ from the user's last explicit selection; see Risks.
- Tenant-access error responses do not reveal whether the organization exists. The only intentional exception is the `409` duplicate-slug response on bootstrap, which confirms that a unique, non-secret slug is taken; enumeration is an accepted trade-off there.

### Performance

- One membership lookup per tenant-scoped request. Acceptable for Phase 1; caching can be added later behind the port.

### Migration

There is no production data yet. The M4 sub-issues own the work:

- #5: organization and membership schema.
- #6: aggregates.
- #7: create-organization-with-owner use case.
- #8: profile and membership management use cases.
- #9: REST endpoints, DTOs and OpenAPI.
- #10: selector resolution (header > claim), the `TenantMembershipVerifier` adapter, `ORG_*` authorities, membership validation, the CORS `allowedHeaders` entry for `X-Organization-Id` (with a preflight/CORS test) and the `/me` projection.
- #11: local seed and Keycloak alignment, realm-role unassignment.
- #12: authorization matrix and cross-tenant/header tests.

## Risks

- **Stale claim default.** A client that switches organizations and then omits the header reverts to the `org_id` claim's organization. Clients must send `X-Organization-Id` consistently after switching. A future discovery or default-selection endpoint can reduce this risk.
- **No discovery endpoint yet.** Clients must obtain organization ids out of band or from the bootstrap response.
- **Header/claim divergence.** Two selectors mean a request can target a different organization than the token's default; this must be reflected in logs and tests.

Recommended follow-ups:

- Add an endpoint to list the authenticated user's organizations and their roles.
- Add a documented criterion for when to cache membership lookups.
- Revisit selector precedence if a persistent default is needed later.

## Alternatives considered

- **Token refresh or Keycloak Admin API update on switch:** rejected. It couples tenant switching to the identity provider, requires refresh or re-login UX, and needs failure compensation across two systems.
- **Persisted server-side active organization:** rejected for Phase 1. It adds new state and a table, a cross-module transaction on switch, and global-per-user semantics that conflict with stateless requests.
- **Server-side session:** rejected. The backend is stateless and Phase 1 has no Redis or session store.

## References

- [Phase 1 blueprint, §12.2](../architecture/blueprint.md)
- [ADR-0007: Use Keycloak for identity and access management](0007-use-keycloak-for-identity.md)
- [ADR-0008: Use RFC 9457 Problem Details for API errors](0008-use-rfc-9457-problem-details.md)
- [ADR-0009: Use organization membership as the role source](0009-use-organization-membership-as-the-role-source.md)
