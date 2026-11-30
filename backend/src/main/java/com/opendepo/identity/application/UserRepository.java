/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.application;

import com.opendepo.identity.domain.IdentityProviderSubject;
import com.opendepo.identity.domain.User;
import java.util.Optional;

public interface UserRepository {

    Optional<User> findByIdentity(IdentityProviderSubject identity);

    boolean insertIfAbsent(User user);

    void updateProfile(User user);
}
