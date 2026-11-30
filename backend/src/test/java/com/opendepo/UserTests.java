/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.User;
import com.opendepo.identity.domain.UserNotActiveException;
import com.opendepo.identity.domain.UserProfile;
import com.opendepo.identity.domain.UserStatus;
import com.opendepo.shared.domain.UserId;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserTests {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-30T11:00:00Z");

    private final UserId userId = new UserId(UUID.fromString("11111111-1111-1111-1111-111111111111"));
    private final IdentityProviderSubject identity =
            new IdentityProviderSubject("http://localhost:8180/realms/opendepo", "subject-1");
    private final UserProfile profile = new UserProfile("user@example.com", "User");

    @Test
    void provisionsActiveUserWithEqualTimestamps() {
        User user = User.provision(userId, identity, profile, NOW);

        assertThat(user.id()).isEqualTo(userId);
        assertThat(user.identity()).isEqualTo(identity);
        assertThat(user.profile()).isEqualTo(profile);
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.createdAt()).isEqualTo(NOW);
        assertThat(user.updatedAt()).isEqualTo(NOW);
        assertThat(user.isActive()).isTrue();
    }

    @Test
    void rejectsNullArgumentsWhenProvisioning() {
        assertThatThrownBy(() -> User.provision(null, identity, profile, NOW)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> User.provision(userId, null, profile, NOW)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> User.provision(userId, identity, null, NOW)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> User.provision(userId, identity, profile, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void refreshesChangedProfileAndUpdatedAtWithoutChangingStatus() {
        User user = User.provision(userId, identity, profile, NOW);
        UserProfile changed = new UserProfile("other@example.com", "Other");

        user.refreshProfile(changed, LATER);

        assertThat(user.profile()).isEqualTo(changed);
        assertThat(user.updatedAt()).isEqualTo(LATER);
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void leavesProfileAndUpdatedAtUntouchedWhenProfileIsUnchanged() {
        User user = User.provision(userId, identity, profile, NOW);

        user.refreshProfile(new UserProfile("user@example.com", "User"), LATER);

        assertThat(user.profile()).isEqualTo(profile);
        assertThat(user.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void disablesAndActivatesIdempotently() {
        User user = User.provision(userId, identity, profile, NOW);

        user.disable(LATER);
        assertThat(user.status()).isEqualTo(UserStatus.DISABLED);
        assertThat(user.isActive()).isFalse();
        assertThat(user.updatedAt()).isEqualTo(LATER);

        user.disable(LATER.plusSeconds(60));
        assertThat(user.updatedAt()).isEqualTo(LATER);

        user.activate(LATER.plusSeconds(120));
        assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.updatedAt()).isEqualTo(LATER.plusSeconds(120));

        user.activate(LATER.plusSeconds(180));
        assertThat(user.updatedAt()).isEqualTo(LATER.plusSeconds(120));
    }

    @Test
    void rejectsDisabledUserWhenRequireActiveIsCalled() {
        User user = User.provision(userId, identity, profile, NOW);
        user.disable(LATER);

        assertThatThrownBy(user::requireActive).isInstanceOf(UserNotActiveException.class);
    }

    @Test
    void reconstitutesStateWithoutChangingValues() {
        User user = User.reconstitute(userId, identity, profile, UserStatus.DISABLED, NOW, LATER);

        assertThat(user.id()).isEqualTo(userId);
        assertThat(user.identity()).isEqualTo(identity);
        assertThat(user.profile()).isEqualTo(profile);
        assertThat(user.status()).isEqualTo(UserStatus.DISABLED);
        assertThat(user.createdAt()).isEqualTo(NOW);
        assertThat(user.updatedAt()).isEqualTo(LATER);
    }

    @Test
    void trimsProfileValuesAndRejectsBlankValues() {
        UserProfile trimmed = new UserProfile("  user@example.com  ", "  User  ");

        assertThat(trimmed.email()).isEqualTo("user@example.com");
        assertThat(trimmed.displayName()).isEqualTo("User");
        assertThatThrownBy(() -> new UserProfile("   ", "User")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UserProfile("user@example.com", "   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UserProfile(null, "User")).isInstanceOf(NullPointerException.class);
    }

    @Test
    void validatesIdentityProviderSubjectAndKeepsSubjectOpaque() {
        IdentityProviderSubject subject =
                new IdentityProviderSubject("http://localhost:8180/realms/opendepo", " subject-1 ");

        assertThat(subject.subject()).isEqualTo(" subject-1 ");
        assertThatThrownBy(() -> new IdentityProviderSubject(" ", "subject"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProviderSubject("issuer", " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IdentityProviderSubject(null, "subject")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new IdentityProviderSubject("issuer", null)).isInstanceOf(NullPointerException.class);
    }
}
