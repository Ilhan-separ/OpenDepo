/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opendepo.identity.application.ProvisionUserCommand;
import com.opendepo.identity.application.ProvisionUserService;
import com.opendepo.identity.application.UserProvisioningException;
import com.opendepo.identity.application.UserRepository;
import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.User;
import com.opendepo.identity.domain.UserNotActiveException;
import com.opendepo.identity.domain.UserProfile;
import com.opendepo.identity.domain.UserStatus;
import com.opendepo.shared.domain.UserId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProvisionUserServiceTests {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-30T11:00:00Z");
    private static final IdentityProviderSubject IDENTITY =
            new IdentityProviderSubject("http://localhost:8180/realms/opendepo", "subject-1");

    private final InMemoryUserRepository repository = new InMemoryUserRepository();
    private final ProvisionUserService service = new ProvisionUserService(repository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void createsAnActiveUserWhenIdentityIsUnknown() {
        UserProfile profile = new UserProfile("user@example.com", "User");

        UserId userId = service.provision(new ProvisionUserCommand(IDENTITY, profile));

        assertThat(userId).isNotNull();
        User stored = repository.findByIdentity(IDENTITY).orElseThrow();
        assertThat(stored.id()).isEqualTo(userId);
        assertThat(stored.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(stored.profile()).isEqualTo(profile);
        assertThat(stored.createdAt()).isEqualTo(NOW);
        assertThat(repository.insertCalls).isEqualTo(1);
        assertThat(repository.updateProfileCalls).isZero();
    }

    @Test
    void reusesTheExistingUserForAKnownIdentity() {
        User existing = User.provision(new UserId(UUID.randomUUID()), IDENTITY, profile("user@example.com"), NOW);
        repository.users.put(IDENTITY, existing);

        UserId userId = service.provision(new ProvisionUserCommand(IDENTITY, profile("user@example.com")));

        assertThat(userId).isEqualTo(existing.id());
        assertThat(repository.insertCalls).isZero();
        assertThat(repository.updateProfileCalls).isEqualTo(1);
    }

    @Test
    void refreshesAChangedProfileForAnExistingUser() {
        User existing = User.provision(new UserId(UUID.randomUUID()), IDENTITY, profile("old@example.com"), NOW);
        repository.users.put(IDENTITY, existing);

        UserId userId = service.provision(new ProvisionUserCommand(IDENTITY, profile("new@example.com")));

        assertThat(userId).isEqualTo(existing.id());
        User stored = repository.findByIdentity(IDENTITY).orElseThrow();
        assertThat(stored.profile().email()).isEqualTo("new@example.com");
        assertThat(stored.updatedAt()).isEqualTo(NOW);
        assertThat(repository.updateProfileCalls).isEqualTo(1);
    }

    @Test
    void doesNotChangeStateWhenTheProfileIsUnchanged() {
        User existing = User.provision(new UserId(UUID.randomUUID()), IDENTITY, profile("user@example.com"), NOW);
        repository.users.put(IDENTITY, existing);

        service.provision(new ProvisionUserCommand(IDENTITY, profile("user@example.com")));

        User stored = repository.findByIdentity(IDENTITY).orElseThrow();
        assertThat(stored.updatedAt()).isEqualTo(NOW);
        assertThat(stored.profile()).isEqualTo(existing.profile());
        assertThat(repository.updateProfileCalls).isEqualTo(1);
    }

    @Test
    void returnsTheWinnerWhenAConcurrentInsertWins() {
        User winner = User.provision(
                new UserId(UUID.fromString("22222222-2222-2222-2222-222222222222")),
                IDENTITY,
                profile("winner@example.com"),
                NOW);
        repository.insertReturnsFalse = true;
        repository.conflictWinner = winner;

        UserId userId = service.provision(new ProvisionUserCommand(IDENTITY, profile("winner@example.com")));

        assertThat(userId).isEqualTo(winner.id());
        assertThat(repository.insertCalls).isEqualTo(1);
        assertThat(repository.updateProfileCalls).isEqualTo(1);
    }

    @Test
    void throwsWhenAnInsertConflictHasNoWinner() {
        repository.insertReturnsFalse = true;

        assertThatThrownBy(() -> service.provision(new ProvisionUserCommand(IDENTITY, profile("user@example.com"))))
                .isInstanceOf(UserProvisioningException.class);
        assertThat(repository.updateProfileCalls).isZero();
    }

    @Test
    void rejectsADisabledUserWithoutUpdatingIt() {
        User disabled = User.provision(new UserId(UUID.randomUUID()), IDENTITY, profile("user@example.com"), NOW);
        disabled.disable(LATER);
        repository.users.put(IDENTITY, disabled);

        assertThatThrownBy(() -> service.provision(new ProvisionUserCommand(IDENTITY, profile("new@example.com"))))
                .isInstanceOf(UserNotActiveException.class);
        assertThat(repository.updateProfileCalls).isZero();
        assertThat(repository.findByIdentity(IDENTITY).orElseThrow().status()).isEqualTo(UserStatus.DISABLED);
    }

    private static UserProfile profile(String email) {
        return new UserProfile(email, "User");
    }

    private static final class InMemoryUserRepository implements UserRepository {

        private final Map<IdentityProviderSubject, User> users = new HashMap<>();
        private boolean insertReturnsFalse;
        private User conflictWinner;
        private int insertCalls;
        private int updateProfileCalls;

        @Override
        public Optional<User> findByIdentity(IdentityProviderSubject identity) {
            return Optional.ofNullable(users.get(identity));
        }

        @Override
        public boolean insertIfAbsent(User user) {
            insertCalls++;
            if (insertReturnsFalse) {
                if (conflictWinner != null) {
                    users.put(user.identity(), conflictWinner);
                }
                return false;
            }
            if (users.containsKey(user.identity())) {
                return false;
            }
            users.put(user.identity(), user);
            return true;
        }

        @Override
        public void updateProfile(User user) {
            updateProfileCalls++;
            users.put(user.identity(), user);
        }
    }
}
