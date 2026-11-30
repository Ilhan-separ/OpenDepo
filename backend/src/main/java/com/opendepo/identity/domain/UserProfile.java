/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.domain;

import java.util.Objects;

public record UserProfile(String email, String displayName) {

    public UserProfile {
        email = Objects.requireNonNull(email, "email must not be null").trim();
        displayName = Objects.requireNonNull(displayName, "displayName must not be null")
                .trim();
        if (email.isEmpty()) {
            throw new IllegalArgumentException("email must not be blank");
        }
        if (displayName.isEmpty()) {
            throw new IllegalArgumentException("displayName must not be blank");
        }
    }
}
