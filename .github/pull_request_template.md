# Pull request

## Summary

<!-- What changed and why. Link the issue below. -->

## Linked issue

Closes #

## Type of change

- [ ] Feature
- [ ] Bug fix
- [ ] Refactor (no behavior change)
- [ ] Tests
- [ ] Documentation
- [ ] Build or tooling

## Verification

- [ ] `cd backend && ./mvnw verify`
- [ ] `cd backend && ./mvnw spotless:apply` (Java changes)
- [ ] Integration tests with Testcontainers
- [ ] Manual API check (if applicable)

## Tenant and security impact

- [ ] Tenant isolation considered and tested
- [ ] Authorization rules covered
- [ ] No secrets, tokens or production data included
- [ ] Error responses do not leak internal details

## Database and API

- [ ] Flyway migration included (if the schema changed)
- [ ] OpenAPI updated (if the API changed)
- [ ] Backward compatibility considered
- [ ] ADR added or updated (if a decision changed)

## Notes for reviewers

<!-- Trade-offs, follow-ups or areas that need extra attention. -->
