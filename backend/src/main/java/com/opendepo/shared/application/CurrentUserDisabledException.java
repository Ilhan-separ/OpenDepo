/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.application;

public class CurrentUserDisabledException extends RuntimeException {

    public CurrentUserDisabledException(String message) {
        super(message);
    }
}
