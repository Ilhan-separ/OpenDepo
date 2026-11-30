/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opendepo.identity.application.UserEmailConflictException;
import com.opendepo.identity.application.UserRepository;
import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.User;
import com.opendepo.identity.domain.UserProfile;
import com.opendepo.identity.domain.UserStatus;
import com.opendepo.shared.domain.UserId;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Import({TestcontainersConfiguration.class, TestJwtConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class JpaUserRepositoryIntegrationTests {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String ISSUER = "http://localhost:8180/realms/opendepo";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void insertsAndFindsAUserWithVersionZero() {
        IdentityProviderSubject identity = identity();
        UserId id = new UserId(UUID.randomUUID());
        User user = User.provision(id, identity, new UserProfile(email(), "User"), NOW);

        assertThat(userRepository.insertIfAbsent(user)).isTrue();

        User found = userRepository.findByIdentity(identity).orElseThrow();
        assertThat(found.id()).isEqualTo(id);
        assertThat(found.identity()).isEqualTo(identity);
        assertThat(found.profile()).isEqualTo(user.profile());
        assertThat(found.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(found.createdAt()).isEqualTo(NOW);
        assertThat(found.updatedAt()).isEqualTo(NOW);
        assertThat(versionOf(id)).isZero();
    }

    @Test
    void returnsFalseWhenTheIdentityAlreadyExists() {
        IdentityProviderSubject identity = identity();
        User first = User.provision(new UserId(UUID.randomUUID()), identity, new UserProfile(email(), "First"), NOW);
        User duplicate =
                User.provision(new UserId(UUID.randomUUID()), identity, new UserProfile(email(), "Second"), NOW);

        assertThat(userRepository.insertIfAbsent(first)).isTrue();
        assertThat(userRepository.insertIfAbsent(duplicate)).isFalse();
        assertThat(countFor(identity)).isEqualTo(1);
        assertThat(userRepository.findByIdentity(identity).orElseThrow().id()).isEqualTo(first.id());
    }

    @Test
    void enforcesUniqueIssuerAndSubjectInTheDatabase() {
        IdentityProviderSubject identity = identity();

        jdbcTemplate.update(insertSql(), UUID.randomUUID(), identity.issuer(), identity.subject(), email(), "User");

        assertThatThrownBy(() -> jdbcTemplate.update(
                        insertSql(), UUID.randomUUID(), identity.issuer(), identity.subject(), email(), "User"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void enforcesCaseInsensitiveEmailUniquenessPerIssuer() {
        IdentityProviderSubject firstIdentity = identity();
        IdentityProviderSubject secondIdentity = identity();
        User first = User.provision(
                new UserId(UUID.randomUUID()), firstIdentity, new UserProfile("Alice@Example.com", "Alice"), NOW);
        User second = User.provision(
                new UserId(UUID.randomUUID()), secondIdentity, new UserProfile("alice@example.com", "Alice"), NOW);

        assertThat(userRepository.insertIfAbsent(first)).isTrue();
        assertThatThrownBy(() -> userRepository.insertIfAbsent(second)).isInstanceOf(UserEmailConflictException.class);
        assertThat(countFor(secondIdentity)).isZero();
    }

    @Test
    void allowsTheSameEmailForDifferentIssuers() {
        String email = email();
        IdentityProviderSubject first =
                new IdentityProviderSubject(ISSUER + "/one", UUID.randomUUID().toString());
        IdentityProviderSubject second =
                new IdentityProviderSubject(ISSUER + "/two", UUID.randomUUID().toString());

        assertThat(userRepository.insertIfAbsent(
                        User.provision(new UserId(UUID.randomUUID()), first, new UserProfile(email, "User"), NOW)))
                .isTrue();
        assertThat(userRepository.insertIfAbsent(
                        User.provision(new UserId(UUID.randomUUID()), second, new UserProfile(email, "User"), NOW)))
                .isTrue();
    }

    @Test
    void rejectsAnUnknownStatusInTheDatabase() {
        IdentityProviderSubject identity = identity();

        assertThatThrownBy(() -> jdbcTemplate.update(
                        """
                        INSERT INTO app_user (id, issuer, subject, email, display_name, status, created_at, updated_at, version)
                        VALUES (?, ?, ?, ?, ?, ?, now(), now(), 0)
                        """, UUID.randomUUID(), identity.issuer(), identity.subject(), email(), "User", "BOGUS"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void storesCreatedAtAsTimestampWithTimeZone() {
        String dataType = jdbcTemplate.queryForObject("""
                SELECT data_type FROM information_schema.columns
                WHERE table_name = 'app_user' AND column_name = 'created_at'
                """, String.class);

        assertThat(dataType).isEqualTo("timestamp with time zone");
    }

    @Test
    void updateIncrementsTheVersion() {
        IdentityProviderSubject identity = identity();
        User user = User.provision(new UserId(UUID.randomUUID()), identity, new UserProfile(email(), "User"), NOW);
        userRepository.insertIfAbsent(user);

        User loaded = userRepository.findByIdentity(identity).orElseThrow();
        loaded.refreshProfile(new UserProfile(email(), "Updated"), NOW.plusSeconds(60));
        userRepository.updateProfile(loaded);

        User updated = userRepository.findByIdentity(identity).orElseThrow();
        assertThat(updated.profile().displayName()).isEqualTo("Updated");
        assertThat(updated.updatedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(versionOf(user.id())).isEqualTo(1);
    }

    @Test
    void roundTripsADisabledUser() {
        IdentityProviderSubject identity = identity();
        User user = User.provision(new UserId(UUID.randomUUID()), identity, new UserProfile(email(), "User"), NOW);
        userRepository.insertIfAbsent(user);

        jdbcTemplate.update(
                "UPDATE app_user SET status = 'DISABLED' WHERE id = ?",
                user.id().value());

        assertThat(userRepository.findByIdentity(identity).orElseThrow().status())
                .isEqualTo(UserStatus.DISABLED);
    }

    @Test
    void updateProfileDoesNotReactivateUserDisabledAfterLoad() {
        IdentityProviderSubject identity = identity();
        User user = User.provision(new UserId(UUID.randomUUID()), identity, new UserProfile(email(), "User"), NOW);
        userRepository.insertIfAbsent(user);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            User loaded = userRepository.findByIdentity(identity).orElseThrow();
            assertThat(loaded.status()).isEqualTo(UserStatus.ACTIVE);

            jdbcTemplate.update(
                    "UPDATE app_user SET status = 'DISABLED' WHERE id = ?",
                    loaded.id().value());

            loaded.refreshProfile(new UserProfile(email(), "Updated"), NOW.plusSeconds(60));
            userRepository.updateProfile(loaded);
        });

        assertThat(statusOf(user.id())).isEqualTo("DISABLED");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT display_name FROM app_user WHERE id = ?",
                        String.class,
                        user.id().value()))
                .isEqualTo("Updated");
    }

    @Test
    void updateProfileWithUnchangedProfileDoesNotChangeVersionOrUpdatedAt() {
        IdentityProviderSubject identity = identity();
        User user = User.provision(new UserId(UUID.randomUUID()), identity, new UserProfile(email(), "User"), NOW);
        userRepository.insertIfAbsent(user);

        User loaded = userRepository.findByIdentity(identity).orElseThrow();
        userRepository.updateProfile(loaded);

        assertThat(versionOf(user.id())).isZero();
        Boolean updatedAtUnchanged = jdbcTemplate.queryForObject(
                "SELECT updated_at = created_at FROM app_user WHERE id = ?",
                Boolean.class,
                user.id().value());
        assertThat(updatedAtUnchanged).isTrue();
    }

    @Test
    void returnsEmptyForAnUnknownIdentity() {
        assertThat(userRepository.findByIdentity(identity())).isEmpty();
    }

    private static IdentityProviderSubject identity() {
        return new IdentityProviderSubject(ISSUER, UUID.randomUUID().toString());
    }

    private static String email() {
        return UUID.randomUUID() + "@example.com";
    }

    private String insertSql() {
        return """
                INSERT INTO app_user (id, issuer, subject, email, display_name, status, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', now(), now(), 0)
                """;
    }

    private int countFor(IdentityProviderSubject identity) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app_user WHERE issuer = ? AND subject = ?",
                Integer.class,
                identity.issuer(),
                identity.subject());
        return count == null ? 0 : count;
    }

    private long versionOf(UserId id) {
        Long version = jdbcTemplate.queryForObject("SELECT version FROM app_user WHERE id = ?", Long.class, id.value());
        return version == null ? -1 : version;
    }

    private String statusOf(UserId id) {
        return jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, id.value());
    }
}
