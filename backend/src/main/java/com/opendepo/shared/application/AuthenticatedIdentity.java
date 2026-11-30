/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.application;

public record AuthenticatedIdentity(String issuer, String subject, String email, String displayName) {}
