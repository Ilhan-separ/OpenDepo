/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.infrastructure.persistence;

import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.User;
import com.opendepo.identity.domain.UserProfile;
import com.opendepo.identity.domain.UserStatus;
import com.opendepo.shared.domain.UserId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(name = "app_user")
public class UserJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "issuer", nullable = false, updatable = false, columnDefinition = "text")
    private String issuer;

    @Column(name = "subject", nullable = false, updatable = false, columnDefinition = "text")
    private String subject;

    @Column(name = "email", nullable = false, columnDefinition = "text")
    private String email;

    @Column(name = "display_name", nullable = false, columnDefinition = "text")
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected UserJpaEntity() {}

    User toDomain() {
        return User.reconstitute(
                new UserId(id),
                new IdentityProviderSubject(issuer, subject),
                new UserProfile(email, displayName),
                status,
                createdAt,
                updatedAt);
    }

    void applyProfile(User user) {
        this.email = user.profile().email();
        this.displayName = user.profile().displayName();
        this.updatedAt = user.updatedAt();
    }
}
