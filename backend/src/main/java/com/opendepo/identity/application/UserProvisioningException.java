/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.application;

public class UserProvisioningException extends RuntimeException {

    public UserProvisioningException(String message) {
        super(message);
    }

    public UserProvisioningException(String message, Throwable cause) {
        super(message, cause);
    }
}
