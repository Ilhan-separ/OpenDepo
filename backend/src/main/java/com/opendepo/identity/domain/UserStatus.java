/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.domain;

public enum UserStatus {
    ACTIVE,
    DISABLED;

    public boolean isActive() {
        return this == ACTIVE;
    }
}
