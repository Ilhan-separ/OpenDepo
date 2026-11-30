/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.domain;

import java.util.Objects;

/**
 * Natural key that links an internal user to an identity-provider principal.
 *
 * <p>The subject is opaque and is intentionally not trimmed or normalised.
 */
public record IdentityProviderSubject(String issuer, String subject) {

    public IdentityProviderSubject {
        Objects.requireNonNull(issuer, "issuer must not be null");
        Objects.requireNonNull(subject, "subject must not be null");
        if (issuer.isBlank()) {
            throw new IllegalArgumentException("issuer must not be blank");
        }
        if (subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
    }
}
