/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.application;

public class CurrentUserEmailConflictException extends RuntimeException {

    public CurrentUserEmailConflictException(String message) {
        super(message);
    }

    public CurrentUserEmailConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
