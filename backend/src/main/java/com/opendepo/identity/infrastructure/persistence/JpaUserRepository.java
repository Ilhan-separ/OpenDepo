/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.infrastructure.persistence;

import com.opendepo.identity.application.UserEmailConflictException;
import com.opendepo.identity.application.UserProvisioningException;
import com.opendepo.identity.application.UserRepository;
import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.User;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JpaUserRepository implements UserRepository {

    private static final String INSERT_SQL = """
            INSERT INTO app_user (id, issuer, subject, email, display_name, status, created_at, updated_at, version)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)
            ON CONFLICT (issuer, subject) DO NOTHING
            """;

    private final UserJpaRepository jpaRepository;
    private final JdbcTemplate jdbcTemplate;

    public JpaUserRepository(UserJpaRepository jpaRepository, JdbcTemplate jdbcTemplate) {
        this.jpaRepository = jpaRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<User> findByIdentity(IdentityProviderSubject identity) {
        return jpaRepository
                .findByIssuerAndSubject(identity.issuer(), identity.subject())
                .map(UserJpaEntity::toDomain);
    }

    @Override
    public boolean insertIfAbsent(User user) {
        try {
            // The (issuer, lower(email)) expression index is enforced by the database; a conflict
            // there is a real conflict and must not be retried as a lost insert race.
            int inserted = jdbcTemplate.update(
                    INSERT_SQL,
                    user.id().value(),
                    user.identity().issuer(),
                    user.identity().subject(),
                    user.profile().email(),
                    user.profile().displayName(),
                    user.status().name(),
                    toOffsetDateTime(user.createdAt()),
                    toOffsetDateTime(user.updatedAt()));
            return inserted == 1;
        } catch (DataIntegrityViolationException ex) {
            // ON CONFLICT (issuer, subject) DO NOTHING handles a lost identity race, so a constraint
            // violation here is the case-insensitive email index or another non-retryable conflict.
            throw new UserEmailConflictException("The user's email address is already in use.", ex);
        }
    }

    @Override
    public void updateProfile(User user) {
        UserJpaEntity entity = jpaRepository
                .findById(user.id().value())
                .orElseThrow(
                        () -> new UserProvisioningException("User " + user.id().value() + " does not exist."));
        entity.applyProfile(user);
        try {
            jpaRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            // Only profile fields are mutated here, so the only unique conflict is the email index.
            throw new UserEmailConflictException("The user's email address is already in use.", ex);
        }
    }

    private OffsetDateTime toOffsetDateTime(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
