/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.application;

public class UserEmailConflictException extends UserProvisioningException {

    public UserEmailConflictException(String message) {
        super(message);
    }

    public UserEmailConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
