/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.opendepo.shared.application.AuthenticatedIdentity;
import com.opendepo.shared.application.CurrentUserDisabledException;
import com.opendepo.shared.application.CurrentUserEmailConflictException;
import com.opendepo.shared.application.CurrentUserResolutionException;
import com.opendepo.shared.domain.UserId;
import com.opendepo.shared.infrastructure.web.ProblemDetailsFactory;
import com.opendepo.shared.infrastructure.web.ProblemDetailsWriter;
import com.opendepo.shared.infrastructure.web.RequestIdFilter;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class CurrentUserFilterTests {

    private static final String ISSUER = "http://localhost:8180/realms/opendepo";
    private static final String SUBJECT = "subject-1";
    private static final String EMAIL = "user@example.com";
    private static final String REQUEST_ID = "request-1";

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .build();
    private final ProblemDetailsWriter problemDetailsWriter =
            new ProblemDetailsWriter(objectMapper, new ProblemDetailsFactory());

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void resolvesTheInternalUserAndStoresItOnTheRequest() throws Exception {
        UserId userId = new UserId(UUID.randomUUID());
        AtomicReference<AuthenticatedIdentity> captured = new AtomicReference<>();
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    captured.set(identity);
                    return userId;
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, "User", null));

        filter.doFilter(request, response, chain);

        assertThat(request.getAttribute(CurrentUserFilter.USER_ID_ATTRIBUTE)).isEqualTo(userId);
        assertThat(captured.get()).isEqualTo(new AuthenticatedIdentity(ISSUER, SUBJECT, EMAIL, "User"));
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void fallsBackToPreferredUsernameAndThenSubjectForTheDisplayName() throws Exception {
        AtomicReference<String> displayName = new AtomicReference<>();
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    displayName.set(identity.displayName());
                    return new UserId(UUID.randomUUID());
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, null, "preferred-user"));

        filter.doFilter(request, response, chain);
        assertThat(displayName.get()).isEqualTo("preferred-user");

        displayName.set(null);
        MockHttpServletRequest secondRequest = apiRequest();
        MockHttpServletResponse secondResponse = new MockHttpServletResponse();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, null, null));

        filter.doFilter(secondRequest, secondResponse, new MockFilterChain());
        assertThat(displayName.get()).isEqualTo(SUBJECT);
    }

    @Test
    void skipsRequestsOutsideTheApi() throws Exception {
        AtomicBoolean resolved = new AtomicBoolean(false);
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    resolved.set(true);
                    return new UserId(UUID.randomUUID());
                },
                problemDetailsWriter);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, "User", null));

        filter.doFilter(request, response, chain);

        assertThat(resolved).isFalse();
        assertThat(request.getAttribute(CurrentUserFilter.USER_ID_ATTRIBUTE)).isNull();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void skipsRequestsWithoutJwtAuthentication() throws Exception {
        AtomicBoolean resolved = new AtomicBoolean(false);
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    resolved.set(true);
                    return new UserId(UUID.randomUUID());
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(resolved).isFalse();
        assertThat(request.getAttribute(CurrentUserFilter.USER_ID_ATTRIBUTE)).isNull();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void rejectsATokenWithoutIssuer() throws Exception {
        assertUserContextInvalid(jwt(SUBJECT, null, EMAIL, "User", null));
    }

    @Test
    void rejectsATokenWithoutSubject() throws Exception {
        assertUserContextInvalid(jwt(null, ISSUER, EMAIL, "User", null));
    }

    @Test
    void rejectsATokenWithoutEmail() throws Exception {
        assertUserContextInvalid(jwt(SUBJECT, ISSUER, null, "User", null));
    }

    @Test
    void rejectsADisabledUserWithAProblemDetailsResponse() throws Exception {
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    throw new CurrentUserDisabledException("disabled");
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, "User", null));

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        JsonNode problem = objectMapper.readTree(response.getContentAsString());
        assertThat(problem.get("code").asText()).isEqualTo("USER_DISABLED");
        assertThat(problem.get("requestId").asText()).isEqualTo(REQUEST_ID);
    }

    @Test
    void rejectsAnEmailConflictAsAnInvalidUserContext() throws Exception {
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    throw new CurrentUserEmailConflictException(
                            "conflict", new IllegalStateException("other-account@example.com"));
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, "User", null));

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        JsonNode problem = objectMapper.readTree(response.getContentAsString());
        assertThat(problem.get("code").asText()).isEqualTo("USER_CONTEXT_INVALID");
        assertThat(problem.get("requestId").asText()).isEqualTo(REQUEST_ID);
        assertThat(response.getContentAsString()).doesNotContain("other-account@example.com");
    }

    @Test
    void returnsAnInternalErrorWithoutLeakingTheCause() throws Exception {
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    throw new CurrentUserResolutionException(
                            "resolution failed", new IllegalStateException("database secret"));
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        authenticate(jwt(SUBJECT, ISSUER, EMAIL, "User", null));

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        JsonNode problem = objectMapper.readTree(response.getContentAsString());
        assertThat(problem.get("code").asText()).isEqualTo("INTERNAL_ERROR");
        assertThat(problem.get("requestId").asText()).isEqualTo(REQUEST_ID);
        assertThat(response.getContentAsString()).doesNotContain("database secret");
    }

    private void assertUserContextInvalid(JwtAuthenticationToken authentication) throws Exception {
        AtomicBoolean resolved = new AtomicBoolean(false);
        CurrentUserFilter filter = new CurrentUserFilter(
                identity -> {
                    resolved.set(true);
                    return new UserId(UUID.randomUUID());
                },
                problemDetailsWriter);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        authenticate(authentication);

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(resolved).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        JsonNode problem = objectMapper.readTree(response.getContentAsString());
        assertThat(problem.get("code").asText()).isEqualTo("USER_CONTEXT_INVALID");
        assertThat(problem.get("requestId").asText()).isEqualTo(REQUEST_ID);
    }

    private MockHttpServletRequest apiRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/me");
        request.setAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE, REQUEST_ID);
        return request;
    }

    private static void authenticate(JwtAuthenticationToken authentication) {
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static JwtAuthenticationToken jwt(
            String subject, String issuer, String email, String name, String preferredUsername) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "none");
        if (subject != null) {
            builder.subject(subject);
        }
        if (issuer != null) {
            builder.claim("iss", issuer);
        }
        if (email != null) {
            builder.claim("email", email);
        }
        if (name != null) {
            builder.claim("name", name);
        }
        if (preferredUsername != null) {
            builder.claim("preferred_username", preferredUsername);
        }
        return new JwtAuthenticationToken(builder.build());
    }
}
