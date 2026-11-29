# Contributing to OpenDepo

OpenDepo is an open-source, multi-tenant B2B procurement platform. Contributions are welcome as focused issues and pull requests that respect the module boundaries and security rules described in [`AGENTS.md`](AGENTS.md) and the [Phase 1 blueprint](docs/architecture/blueprint.md).

## Before you start

Read, in this order:

1. [`AGENTS.md`](AGENTS.md) — engineering principles, module rules and definition of done.
2. [`docs/architecture/blueprint.md`](docs/architecture/blueprint.md) — Phase 1 scope, data model, API and security conventions.
3. [`docs/architecture/project-architecture.md`](docs/architecture/project-architecture.md) — product and architecture vision.
4. [`docs/adr/README.md`](docs/adr/README.md) — accepted decisions.

If a request conflicts with the blueprint or an accepted ADR, raise the conflict in the issue before implementing.

## Issue workflow

Every change starts with an issue. Large changes are split into independently testable issues.

### Title format

- Task or feature: `<area>: <imperative outcome>` — for example `organization: add organization and membership schema`.
- Spike: `spike: <question>` — for example `spike: decide tenant role source and organization switching`.
- Epic: `M4 — Organization` — the milestone name.

The milestone carries the phase and module context; do not repeat it in the title.

### Required metadata

| Field | Rule |
| --- | --- |
| Milestone | Exactly one; use the current phase milestone. |
| `type:*` | Exactly one: `epic`, `feature`, `task`, `spike`, `bug`, `docs`, `test` or `security`. |
| `area:*` | One or more affected areas. |
| `priority:*` | One of `p0` (blocks the milestone or security impact), `p1`, `p2`, `p3`. |
| `size:*` | For work items: `s` (up to half a day), `m` (one to three days) or `l` (split before Ready). |
| `status:*` | Add `blocked` or `needs-design` when applicable. |

Use the issue forms in `.github/ISSUE_TEMPLATE/` so the body contains the summary, context, scope, design notes, acceptance criteria, test plan, dependencies and references.

### Definition of Ready

An issue is Ready when:

- The outcome and business value are clear.
- In-scope and out-of-scope work are explicit.
- At least three testable acceptance criteria exist.
- Design notes cover the aggregate, migration, API, events and tenant/authorization impact.
- Dependencies are linked with `Blocked by: #...`.
- The item is sized `s` or `m`; `l` items are split first.

### Definition of Done

An issue is Done when:

- All acceptance criteria are met and the pull request is merged.
- `./mvnw verify` is green.
- Relevant unit, integration, API and architecture tests exist and pass.
- A Flyway migration and integration test are included when the schema changes.
- OpenAPI documentation is updated when the API changes.
- Tenant isolation and authorization are verified.
- Documentation and ADRs are updated when behavior or decisions change.
- No quality gate is bypassed and no secret is committed.

## Branch, commit and pull request

- Branch from `main`: `<type>/<issue-number>-<short-slug>`, for example `feat/42-organization-schema`.
- Use Conventional Commits: `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `chore:`.
- Keep one issue per pull request. If the work grows, split the issue rather than the scope.
- Link the issue in the pull request body with `Closes #<number>`.
- Explain why the change is needed, not only what changed.
- Keep diffs reviewable and do not reformat unrelated code.

## Local verification

```bash
cd backend
./mvnw spotless:apply
./mvnw verify
```

Integration tests require Docker (Testcontainers). The local stack is:

```bash
docker compose up -d --wait
```

## Architecture rules at a glance

- Organize code by business capability under `com.opendepo.<module>`.
- Keep domain code plain Java; no Spring, JPA, HTTP or messaging dependencies.
- Put transactions and authorization in the application layer.
- Put persistence and external clients in infrastructure adapters.
- Expose only the module root as a cross-module API; never import another module's internals.
- Do not query another module's tables or add cross-module foreign keys.
- Use `BigDecimal` for money and UTC timestamps.
- Every organization-owned record is scoped to a tenant and protected by persisted membership validation.

## Security

- Never commit credentials, tokens, private keys or production data.
- Do not trust a client-supplied organization id without membership validation.
- Return RFC 9457 Problem Details without stack traces, secrets or internal details.
- Validate and authorize every request at both organization and role level.

## License

OpenDepo is MIT licensed. Preserve the license and copyright notices. Add `SPDX-License-Identifier: MIT` headers to new source files where appropriate.
