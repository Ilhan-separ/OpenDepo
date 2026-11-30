/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.application;

import com.opendepo.shared.domain.UserId;

/**
 * Resolves the internal user for an authenticated identity-provider principal.
 *
 * <p>Implementations provision a local user when the identity is seen for the first time and must return the
 * stable internal user identifier. A disabled user must be rejected instead of being resolved. The returned
 * identifier is the {@link UserId} that tenant-scoped code uses; it is not the identity-provider subject.
 */
public interface CurrentUserResolver {

    UserId resolve(AuthenticatedIdentity identity);
}
