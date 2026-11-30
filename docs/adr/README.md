# Architecture Decision Records

Architecture Decision Records (ADRs) capture significant decisions and their consequences.

| ADR | Title | Status |
| --- | --- | --- |
| [0001](0001-use-a-modular-monolith-first.md) | Use a modular monolith first | Accepted |
| [0002](0002-use-postgresql-as-primary-database.md) | Use PostgreSQL as the primary database | Accepted |
| [0003](0003-use-spring-modulith-for-module-boundaries.md) | Use Spring Modulith for module boundaries | Accepted |
| [0004](0004-use-a-single-postgresql-schema-in-phase-1.md) | Use a single PostgreSQL schema in Phase 1 | Accepted |
| [0005](0005-use-testcontainers-for-integration-tests.md) | Use Testcontainers for integration tests | Accepted |
| [0006](0006-use-the-mit-license.md) | Use the MIT License | Accepted |
| [0007](0007-use-keycloak-for-identity.md) | Use Keycloak for identity and access management | Accepted (amended by 0009, 0010, 0011) |
| [0008](0008-use-rfc-9457-problem-details.md) | Use RFC 9457 Problem Details for API errors | Accepted |
| [0009](0009-use-organization-membership-as-the-role-source.md) | Use organization membership as the role source | Accepted |
| [0010](0010-use-a-validated-organization-header.md) | Use a validated organization header for active-organization selection | Accepted |
| [0011](0011-use-internal-user-ids-and-jwt-provisioning.md) | Use internal user ids and JWT-backed user provisioning | Accepted |

## Conventions

- Use the next four-digit number in sequence.
- Never delete an accepted ADR; supersede it with a new one.
- Record the context, decision, consequences and alternatives.
- Keep ADRs focused on one decision.
