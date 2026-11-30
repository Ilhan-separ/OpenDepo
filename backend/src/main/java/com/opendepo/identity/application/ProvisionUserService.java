/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.application;

import com.opendepo.identity.domain.User;
import com.opendepo.shared.domain.UserId;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProvisionUserService {

    private final UserRepository userRepository;
    private final Clock clock;

    public ProvisionUserService(UserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public UserId provision(ProvisionUserCommand command) {
        Instant now = clock.instant();
        Optional<User> existing = userRepository.findByIdentity(command.identity());
        if (existing.isPresent()) {
            return refresh(existing.get(), command, now);
        }

        User candidate = User.provision(new UserId(UUID.randomUUID()), command.identity(), command.profile(), now);
        if (userRepository.insertIfAbsent(candidate)) {
            return candidate.id();
        }

        User winner = userRepository
                .findByIdentity(command.identity())
                .orElseThrow(() -> new UserProvisioningException(
                        "User provisioning conflicted but no user was found for the identity."));
        return refresh(winner, command, now);
    }

    private UserId refresh(User user, ProvisionUserCommand command, Instant now) {
        user.requireActive();
        user.refreshProfile(command.profile(), now);
        userRepository.updateProfile(user);
        return user.id();
    }
}
