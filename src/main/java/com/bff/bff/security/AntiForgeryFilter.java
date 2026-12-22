package com.bff.bff.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.bff.bff.common.ErrorResponse;

import tools.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Same-origin protection for every call under /api (document.md section 6.2, "Same origin").
 * Two checks, both answer 403 when they fail:
 *   1. Anti-forgery header: the custom header (default X-Requested-By) must be present and not blank.
 *      The browser session cookie is sent automatically by the browser, so without this check another
 *      website could make the user's browser call /api. Such a site cannot add a custom header.
 *   2. Origin: if the request has an Origin header (browsers always send it on POST), it must be one of
 *      bff.security.allowed-origins. No Origin header (a same-origin GET, curl, Postman) is allowed,
 *      because check 1 already protects the call.
 * Paths outside /api are not checked, so unknown URLs still give a normal 404.
 *
 * This is NOT the login. Session, JWT and "is this user logged in" come later (team lead) and
 * go in a separate security step after this one.
 */
// +2: runs right after RequestIdFilter and GatewayRequestIdForwardFilter, so a rejected call
// still has a request ID in the log and in the 403 body.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class AntiForgeryFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(AntiForgeryFilter.class);

	private final SecurityProperties properties;
	private final ObjectMapper objectMapper;

	public AntiForgeryFilter(SecurityProperties properties, ObjectMapper objectMapper) {
		this.properties = properties;
		this.objectMapper = objectMapper;
	}

	/** Only calls under /api are checked. */
	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getRequestURI();
		return !(path.equals("/api") || path.startsWith("/api/"));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {

		// Check 1: the anti-forgery header
		String forgeryHeader = request.getHeader(properties.antiForgeryHeader());
		if (forgeryHeader == null || forgeryHeader.isBlank()) {
			reject(response, "Missing " + properties.antiForgeryHeader() + " header");
			return;
		}

		// Check 2: the origin, only if the browser sent one
		String origin = request.getHeader("Origin");
		if (origin != null && properties.allowedOrigins().stream().noneMatch(origin::equalsIgnoreCase)) {
			// The origin comes from the browser, so it is logged as it is (single line, in the MDC context).
			log.warn("Rejected request from origin that is not allowed");
			reject(response, "Origin is not allowed");
			return;
		}

		filterChain.doFilter(request, response);
	}

	/** Writes the common error body with status 403. The request is not forwarded. */
	private void reject(HttpServletResponse response, String message) throws IOException {
		response.setStatus(HttpStatus.FORBIDDEN.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		objectMapper.writeValue(response.getOutputStream(), ErrorResponse.of(HttpStatus.FORBIDDEN.value(), message));
	}
}
