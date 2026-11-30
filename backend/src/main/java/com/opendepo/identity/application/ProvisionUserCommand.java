/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.application;

import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.UserProfile;
import java.util.Objects;

public record ProvisionUserCommand(IdentityProviderSubject identity, UserProfile profile) {

    public ProvisionUserCommand {
        Objects.requireNonNull(identity, "identity must not be null");
        Objects.requireNonNull(profile, "profile must not be null");
    }
}
