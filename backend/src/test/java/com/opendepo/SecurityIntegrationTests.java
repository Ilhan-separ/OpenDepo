/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestJwtConfiguration.class, SecurityTestEndpoints.class})
@Testcontainers(disabledWithoutDocker = true)
class SecurityIntegrationTests {

    private static final String ISSUER = "http://localhost:8180/realms/opendepo";
    private static final UUID TENANT_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void rejectsUnauthenticatedRequestsWithProblemDetails() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }

    @Test
    void returnsInternalUserIdForAuthenticatedUser() throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = UUID.randomUUID() + "@example.com";

        MvcResult result = mockMvc.perform(get("/api/v1/me").with(jwtFor(subject, email, "OWNER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(TENANT_ID.toString()))
                .andExpect(jsonPath("$.roles[0]").value("OWNER"))
                .andReturn();

        UUID persistedUserId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE issuer = ? AND subject = ?", UUID.class, ISSUER, subject);
        assertThat(persistedUserId).isNotNull();
        String returnedUserId = JsonPath.read(result.getResponse().getContentAsString(), "$.userId");
        assertThat(returnedUserId).isEqualTo(persistedUserId.toString());
    }

    @Test
    void rejectsTokenWithoutTenantClaim() throws Exception {
        mockMvc.perform(get("/api/v1/me")
                        .with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString())
                                        .claim("iss", ISSUER)
                                        .claim("email", UUID.randomUUID() + "@example.com")
                                        .claim("realm_access", Map.of("roles", List.of("OWNER"))))
                                .authorities(new SimpleGrantedAuthority("ROLE_OWNER"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("TENANT_CONTEXT_INVALID"));
    }

    @Test
    void rejectsTokenWithoutIssuer() throws Exception {
        mockMvc.perform(get("/api/v1/me")
                        .with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString())
                                        .claim("org_id", TENANT_ID.toString())
                                        .claim("email", UUID.randomUUID() + "@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_OWNER"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_CONTEXT_INVALID"));
    }

    @Test
    void rejectsTokenWithoutEmail() throws Exception {
        mockMvc.perform(get("/api/v1/me")
                        .with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString())
                                        .claim("iss", ISSUER)
                                        .claim("org_id", TENANT_ID.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_OWNER"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_CONTEXT_INVALID"));
    }

    @Test
    void rejectsDisabledUser() throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = UUID.randomUUID() + "@example.com";
        jdbcTemplate.update("""
                INSERT INTO app_user (id, issuer, subject, email, display_name, status, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, 'DISABLED', now(), now(), 0)
                """, UUID.randomUUID(), ISSUER, subject, email, "Disabled User");

        mockMvc.perform(get("/api/v1/me").with(jwtFor(subject, email, "OWNER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_DISABLED"));
    }

    @Test
    void rejectsDuplicateEmailForAnotherSubject() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        String firstSubject = UUID.randomUUID().toString();
        mockMvc.perform(get("/api/v1/me").with(jwtFor(firstSubject, email, "OWNER")))
                .andExpect(status().isOk());

        String secondSubject = UUID.randomUUID().toString();
        mockMvc.perform(get("/api/v1/me").with(jwtFor(secondSubject, email, "OWNER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_CONTEXT_INVALID"));

        Integer persistedRows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM app_user WHERE subject = ?", Integer.class, secondSubject);
        assertThat(persistedRows).isZero();
    }

    @Test
    void rejectsDuplicateEmailWhenRefreshingAnExistingProfile() throws Exception {
        String emailA = UUID.randomUUID() + "@example.com";
        String emailB = UUID.randomUUID() + "@example.com";
        String subjectA = UUID.randomUUID().toString();
        String subjectB = UUID.randomUUID().toString();

        mockMvc.perform(get("/api/v1/me").with(jwtFor(subjectA, emailA, "OWNER")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/me").with(jwtFor(subjectB, emailB, "OWNER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/me").with(jwtFor(subjectB, emailA, "OWNER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_CONTEXT_INVALID"));

        assertThat(emailFor(subjectB)).isEqualTo(emailB);
        assertThat(emailFor(subjectA)).isEqualTo(emailA);
    }

    @Test
    void rejectsMissingIssuerBeforeTenantContext() throws Exception {
        mockMvc.perform(get("/api/v1/me")
                        .with(jwtWithoutIssuerOrTenant(
                                UUID.randomUUID().toString(), UUID.randomUUID() + "@example.com", "OWNER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_CONTEXT_INVALID"));
    }

    @Test
    void rejectsDisabledUserBeforeTenantContext() throws Exception {
        String subject = UUID.randomUUID().toString();
        String email = UUID.randomUUID() + "@example.com";
        jdbcTemplate.update("""
                INSERT INTO app_user (id, issuer, subject, email, display_name, status, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, 'DISABLED', now(), now(), 0)
                """, UUID.randomUUID(), ISSUER, subject, email, "Disabled User");

        mockMvc.perform(get("/api/v1/me").with(jwtWithoutTenant(subject, email, "OWNER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("USER_DISABLED"));
    }

    @Test
    void enforcesMethodSecurity() throws Exception {
        mockMvc.perform(get("/api/v1/test/owner").with(authenticatedJwt("BUYER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/test/owner").with(authenticatedJwt("OWNER")))
                .andExpect(status().isOk());
    }

    private RequestPostProcessor authenticatedJwt(String role) {
        return jwtFor(UUID.randomUUID().toString(), UUID.randomUUID() + "@example.com", role);
    }

    private RequestPostProcessor jwtFor(String subject, String email, String role) {
        return jwt().jwt(jwt -> jwt.subject(subject)
                        .claim("iss", ISSUER)
                        .claim("email", email)
                        .claim("name", "Test User")
                        .claim("org_id", TENANT_ID.toString())
                        .claim("realm_access", Map.of("roles", List.of(role))))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private RequestPostProcessor jwtWithoutTenant(String subject, String email, String role) {
        return jwt().jwt(jwt -> jwt.subject(subject)
                        .claim("iss", ISSUER)
                        .claim("email", email)
                        .claim("name", "Test User")
                        .claim("realm_access", Map.of("roles", List.of(role))))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private RequestPostProcessor jwtWithoutIssuerOrTenant(String subject, String email, String role) {
        return jwt().jwt(jwt -> jwt.subject(subject)
                        .claim("email", email)
                        .claim("name", "Test User")
                        .claim("realm_access", Map.of("roles", List.of(role))))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private String emailFor(String subject) {
        return jdbcTemplate.queryForObject(
                "SELECT email FROM app_user WHERE issuer = ? AND subject = ?", String.class, ISSUER, subject);
    }
}
