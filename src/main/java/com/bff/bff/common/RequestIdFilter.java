package com.bff.bff.common;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request a request ID.
 * If the browser sent a valid X-Request-ID it is reused, otherwise a new one is generated.
 * The ID is put in the MDC (shows in every log line) and returned in the response header.
 * The gateway filter reads it from the MDC when it calls a microservice.
 */
// HIGHEST_PRECEDENCE = runs before every other filter, so even a rejected request
// (for example a future 401 from a security filter) still has a request ID.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

	private final RequestIdGenerator requestIdGenerator;

	public RequestIdFilter(RequestIdGenerator requestIdGenerator) {
		this.requestIdGenerator = requestIdGenerator;
	}

	/**
	 * Runs once for every incoming request, before the controller.
	 * Steps: decide the ID, store it for logging, add it to the response, run the rest, clean up.
	 */
	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {

		// 1. Take the ID sent by the browser, but only if it passes the safety check
		String requestId = request.getHeader(HeaderNames.REQUEST_ID);
		if (!requestIdGenerator.isValid(requestId)) {
			requestId = requestIdGenerator.generate();
		}

		// 2. Put it in the MDC so every log line of this request shows it,
		//    and so the gateway filter can read it later
		MDC.put(HeaderNames.MDC_REQUEST_ID, requestId);
		// 3. Return it to the caller (also on error responses)
		response.setHeader(HeaderNames.REQUEST_ID, requestId);
		try {
			// 4. Continue with the rest of the filters and the controller
			filterChain.doFilter(request, response);
		} finally {
			// Threads are reused by the pool, so always clear the MDC
			MDC.remove(HeaderNames.MDC_REQUEST_ID);
		}
	}
}
