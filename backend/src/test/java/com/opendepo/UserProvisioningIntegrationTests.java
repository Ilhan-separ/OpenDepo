/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opendepo.identity.application.ProvisionUserCommand;
import com.opendepo.identity.application.ProvisionUserService;
import com.opendepo.identity.application.UserProvisioningException;
import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.UserNotActiveException;
import com.opendepo.identity.domain.UserProfile;
import com.opendepo.shared.domain.UserId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Import({TestcontainersConfiguration.class, TestJwtConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class UserProvisioningIntegrationTests {

    private static final String ISSUER = "http://localhost:8180/realms/opendepo";

    @Autowired
    private ProvisionUserService provisionUserService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void createsExactlyOneUserOnFirstProvision() {
        IdentityProviderSubject identity = identity();

        UserId userId = provisionUserService.provision(command(identity, new UserProfile(email(), "User")));

        assertThat(userId).isNotNull();
        assertThat(countFor(identity)).isEqualTo(1);
        assertThat(idFor(identity)).isEqualTo(userId.value());
    }

    @Test
    void reusesTheUserOnSubsequentProvisions() {
        IdentityProviderSubject identity = identity();
        UserId first = provisionUserService.provision(command(identity, new UserProfile(email(), "User")));

        UserId second = provisionUserService.provision(command(identity, new UserProfile(email(), "User")));

        assertThat(second).isEqualTo(first);
        assertThat(countFor(identity)).isEqualTo(1);
    }

    @Test
    void refreshesAChangedProfile() {
        IdentityProviderSubject identity = identity();
        UserId userId = provisionUserService.provision(command(identity, new UserProfile(email(), "Original Name")));

        String updatedEmail = email();
        provisionUserService.provision(command(identity, new UserProfile(updatedEmail, "Updated Name")));

        assertThat(jdbcTemplate.queryForObject("SELECT email FROM app_user WHERE id = ?", String.class, userId.value()))
                .isEqualTo(updatedEmail);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT display_name FROM app_user WHERE id = ?", String.class, userId.value()))
                .isEqualTo("Updated Name");
    }

    @Test
    void concurrentFirstRequestsResolveToOneUserAndOneRow() throws Exception {
        IdentityProviderSubject identity = identity();
        ProvisionUserCommand command = command(identity, new UserProfile(email(), "User"));
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<UserId>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return provisionUserService.provision(command);
                }));
            }
            start.countDown();

            List<UserId> ids = new ArrayList<>();
            for (Future<UserId> future : futures) {
                ids.add(future.get(30, TimeUnit.SECONDS));
            }

            assertThat(ids).containsOnly(ids.getFirst());
            assertThat(countFor(identity)).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void doesNotReactivateADisabledUser() {
        IdentityProviderSubject identity = identity();
        UserId userId = provisionUserService.provision(command(identity, new UserProfile(email(), "User")));
        jdbcTemplate.update("UPDATE app_user SET status = 'DISABLED' WHERE id = ?", userId.value());

        assertThatThrownBy(() -> provisionUserService.provision(command(identity, new UserProfile(email(), "User"))))
                .isInstanceOf(UserNotActiveException.class);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM app_user WHERE id = ?", String.class, userId.value()))
                .isEqualTo("DISABLED");
    }

    @Test
    void rejectsDuplicateEmailForADifferentSubjectAndCreatesNoRow() {
        String email = email();
        IdentityProviderSubject first = identity();
        IdentityProviderSubject second = identity();
        provisionUserService.provision(command(first, new UserProfile(email, "First")));

        assertThatThrownBy(() -> provisionUserService.provision(command(second, new UserProfile(email, "Second"))))
                .isInstanceOf(UserProvisioningException.class);
        assertThat(countFor(second)).isZero();
    }

    private static ProvisionUserCommand command(IdentityProviderSubject identity, UserProfile profile) {
        return new ProvisionUserCommand(identity, profile);
    }

    private static IdentityProviderSubject identity() {
        return new IdentityProviderSubject(ISSUER, UUID.randomUUID().toString());
    }

    private static String email() {
        return UUID.randomUUID() + "@example.com";
    }

    private int countFor(IdentityProviderSubject identity) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app_user WHERE issuer = ? AND subject = ?",
                Integer.class,
                identity.issuer(),
                identity.subject());
        return count == null ? 0 : count;
    }

    private UUID idFor(IdentityProviderSubject identity) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE issuer = ? AND subject = ?",
                UUID.class,
                identity.issuer(),
                identity.subject());
    }
}
