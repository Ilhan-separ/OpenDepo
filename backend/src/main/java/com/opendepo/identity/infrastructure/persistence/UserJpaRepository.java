/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.identity.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserJpaRepository extends JpaRepository<UserJpaEntity, UUID> {

    Optional<UserJpaEntity> findByIssuerAndSubject(String issuer, String subject);
}
