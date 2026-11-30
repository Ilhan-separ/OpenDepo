/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.domain;

import com.opendepo.shared.domain.UserId;
import java.time.Instant;
import java.util.Objects;

public final class User {

    private final UserId id;
    private final IdentityProviderSubject identity;
    private final Instant createdAt;
    private UserProfile profile;
    private UserStatus status;
    private Instant updatedAt;

    private User(
            UserId id,
            IdentityProviderSubject identity,
            UserProfile profile,
            UserStatus status,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.identity = Objects.requireNonNull(identity, "identity must not be null");
        this.profile = Objects.requireNonNull(profile, "profile must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    public static User provision(UserId id, IdentityProviderSubject identity, UserProfile profile, Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return new User(id, identity, profile, UserStatus.ACTIVE, now, now);
    }

    public static User reconstitute(
            UserId id,
            IdentityProviderSubject identity,
            UserProfile profile,
            UserStatus status,
            Instant createdAt,
            Instant updatedAt) {
        return new User(id, identity, profile, status, createdAt, updatedAt);
    }

    public void refreshProfile(UserProfile profile, Instant now) {
        Objects.requireNonNull(profile, "profile must not be null");
        Objects.requireNonNull(now, "now must not be null");
        if (this.profile.equals(profile)) {
            return;
        }
        this.profile = profile;
        this.updatedAt = now;
    }

    public void disable(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.status == UserStatus.DISABLED) {
            return;
        }
        this.status = UserStatus.DISABLED;
        this.updatedAt = now;
    }

    public void activate(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.status == UserStatus.ACTIVE) {
            return;
        }
        this.status = UserStatus.ACTIVE;
        this.updatedAt = now;
    }

    public void requireActive() {
        if (!isActive()) {
            throw new UserNotActiveException("User " + id.value() + " is not active.");
        }
    }

    public boolean isActive() {
        return status.isActive();
    }

    public UserId id() {
        return id;
    }

    public IdentityProviderSubject identity() {
        return identity;
    }

    public UserProfile profile() {
        return profile;
    }

    public UserStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
