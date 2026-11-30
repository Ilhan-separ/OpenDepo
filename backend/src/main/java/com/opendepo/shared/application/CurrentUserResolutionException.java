/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.application;

public class CurrentUserResolutionException extends RuntimeException {

    public CurrentUserResolutionException(String message) {
        super(message);
    }

    public CurrentUserResolutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
