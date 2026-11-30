# Documentation

Start here if you are new to OpenDepo.

## Architecture

- [Phase 1 technical blueprint](architecture/blueprint.md) — concrete module, data, API, security and delivery plan for the modular monolith.
- [Project architecture](architecture/project-architecture.md) — full product and architecture vision, including later phases.

## Decisions

Architecture Decision Records live in [`adr/`](adr/).

- [ADR index](adr/README.md)

## Development

- [Tenant context: Keycloak realm and local seed](development/tenant-context.md) — local Keycloak and PostgreSQL alignment for the tenant-context decisions.

## Conventions

- English is used for code, documentation, commit messages and identifiers.
- Decisions that affect module boundaries, data ownership, security or deployment must be recorded as an ADR.
