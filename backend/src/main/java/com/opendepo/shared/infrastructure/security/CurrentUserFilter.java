/*
 * SPDX-License-Identifier: MIT
 */
package com.opendepo.shared.infrastructure.security;

import com.opendepo.shared.application.AuthenticatedIdentity;
import com.opendepo.shared.application.CurrentUserDisabledException;
import com.opendepo.shared.application.CurrentUserEmailConflictException;
import com.opendepo.shared.application.CurrentUserResolutionException;
import com.opendepo.shared.application.CurrentUserResolver;
import com.opendepo.shared.application.TenantContextException;
import com.opendepo.shared.domain.UserId;
import com.opendepo.shared.infrastructure.web.ProblemDetailsWriter;
import com.opendepo.shared.infrastructure.web.RequestIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

public class CurrentUserFilter extends OncePerRequestFilter {

    public static final String USER_ID_ATTRIBUTE = "opendepo.currentUserId";

    private static final Logger log = LoggerFactory.getLogger(CurrentUserFilter.class);
    private static final String ISSUER_CLAIM = "iss";
    private static final String EMAIL_CLAIM = "email";
    private static final String NAME_CLAIM = "name";
    private static final String PREFERRED_USERNAME_CLAIM = "preferred_username";

    private final CurrentUserResolver currentUserResolver;
    private final ProblemDetailsWriter problemDetailsWriter;

    public CurrentUserFilter(CurrentUserResolver currentUserResolver, ProblemDetailsWriter problemDetailsWriter) {
        this.currentUserResolver = currentUserResolver;
        this.problemDetailsWriter = problemDetailsWriter;
    }

    public static UserId currentUserId(HttpServletRequest request) {
        Object userId = request.getAttribute(USER_ID_ATTRIBUTE);
        if (userId instanceof UserId resolved) {
            return resolved;
        }
        throw new TenantContextException("The current user has not been resolved for this request.");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!request.getRequestURI().startsWith("/api/")) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            filterChain.doFilter(request, response);
            return;
        }

        Jwt jwt = jwtAuthentication.getToken();
        String issuer = jwt.getClaimAsString(ISSUER_CLAIM);
        String subject = jwt.getSubject();
        String email = jwt.getClaimAsString(EMAIL_CLAIM);
        if (isBlank(issuer) || isBlank(subject) || isBlank(email)) {
            problemDetailsWriter.write(
                    request,
                    response,
                    HttpStatus.FORBIDDEN,
                    "User context is invalid",
                    "USER_CONTEXT_INVALID",
                    "The token is missing required user claims.");
            return;
        }

        UserId userId;
        try {
            userId = currentUserResolver.resolve(
                    new AuthenticatedIdentity(issuer, subject, email, displayName(jwt, subject)));
        } catch (CurrentUserDisabledException ex) {
            log.warn("Rejected request for a disabled user [requestId={}]", requestId(request));
            problemDetailsWriter.write(
                    request,
                    response,
                    HttpStatus.FORBIDDEN,
                    "User is disabled",
                    "USER_DISABLED",
                    "The user account is disabled.");
            return;
        } catch (CurrentUserEmailConflictException ex) {
            log.warn(
                    "Rejected request because the user's email is associated with another account [requestId={}]",
                    requestId(request));
            problemDetailsWriter.write(
                    request,
                    response,
                    HttpStatus.FORBIDDEN,
                    "User context is invalid",
                    "USER_CONTEXT_INVALID",
                    "The user's email address is already associated with another account.");
            return;
        } catch (CurrentUserResolutionException ex) {
            log.error("Failed to resolve the current user [requestId={}]", requestId(request), ex);
            problemDetailsWriter.write(
                    request,
                    response,
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Internal server error",
                    "INTERNAL_ERROR",
                    "An unexpected error occurred.");
            return;
        }

        request.setAttribute(USER_ID_ATTRIBUTE, userId);
        filterChain.doFilter(request, response);
    }

    private static String displayName(Jwt jwt, String subject) {
        String name = jwt.getClaimAsString(NAME_CLAIM);
        if (!isBlank(name)) {
            return name;
        }
        String preferredUsername = jwt.getClaimAsString(PREFERRED_USERNAME_CLAIM);
        if (!isBlank(preferredUsername)) {
            return preferredUsername;
        }
        return subject;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
    }
}
