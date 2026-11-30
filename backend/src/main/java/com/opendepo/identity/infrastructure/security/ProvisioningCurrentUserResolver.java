/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.infrastructure.security;

import com.opendepo.identity.application.ProvisionUserCommand;
import com.opendepo.identity.application.ProvisionUserService;
import com.opendepo.identity.application.UserEmailConflictException;
import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.UserNotActiveException;
import com.opendepo.identity.domain.UserProfile;
import com.opendepo.shared.application.AuthenticatedIdentity;
import com.opendepo.shared.application.CurrentUserDisabledException;
import com.opendepo.shared.application.CurrentUserEmailConflictException;
import com.opendepo.shared.application.CurrentUserResolutionException;
import com.opendepo.shared.application.CurrentUserResolver;
import com.opendepo.shared.domain.UserId;
import org.springframework.stereotype.Component;

@Component
public class ProvisioningCurrentUserResolver implements CurrentUserResolver {

    private final ProvisionUserService provisionUserService;

    public ProvisioningCurrentUserResolver(ProvisionUserService provisionUserService) {
        this.provisionUserService = provisionUserService;
    }

    @Override
    public UserId resolve(AuthenticatedIdentity identity) {
        ProvisionUserCommand command = new ProvisionUserCommand(
                new IdentityProviderSubject(identity.issuer(), identity.subject()),
                new UserProfile(identity.email(), identity.displayName()));
        try {
            return provisionUserService.provision(command);
        } catch (UserEmailConflictException ex) {
            throw new CurrentUserEmailConflictException(
                    "The user's email address is already associated with another account.", ex);
        } catch (UserNotActiveException ex) {
            throw new CurrentUserDisabledException("The current user is disabled.");
        } catch (RuntimeException ex) {
            throw new CurrentUserResolutionException("Failed to resolve the current user.", ex);
        }
    }
}
