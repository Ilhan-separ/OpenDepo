/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.domain;

public class UserNotActiveException extends RuntimeException {

    public UserNotActiveException(String message) {
        super(message);
    }
}
