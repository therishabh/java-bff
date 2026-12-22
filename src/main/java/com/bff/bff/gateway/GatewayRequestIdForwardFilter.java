package com.bff.bff.gateway;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Set;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.bff.bff.common.HeaderNames;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Problem: the gateway forwards the browser's headers as they are. But the request id the BFF
 * decided on (RequestIdFilter, kept in MDC) can differ from the browser's header: the browser may
 * have sent none, or an invalid one that RequestIdFilter replaced.
 *
 * Fix: this filter runs right after RequestIdFilter and makes the incoming request "look like" it
 * carries the BFF's request id in X-Request-ID. The gateway then forwards that value to the microservice,
 * so BFF logs and microservice logs show the same id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class GatewayRequestIdForwardFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String requestId = MDC.get(HeaderNames.MDC_REQUEST_ID);
		chain.doFilter(requestId == null ? request : new WithRequestId(request, requestId), response);
	}

	/** Request wrapper: answers X-Request-ID with the BFF's id, everything else is untouched. */
	private static class WithRequestId extends HttpServletRequestWrapper {

		private final String requestId;

		WithRequestId(HttpServletRequest request, String requestId) {
			super(request);
			this.requestId = requestId;
		}

		@Override
		public String getHeader(String name) {
			return HeaderNames.REQUEST_ID.equalsIgnoreCase(name) ? requestId : super.getHeader(name);
		}

		@Override
		public Enumeration<String> getHeaders(String name) {
			return HeaderNames.REQUEST_ID.equalsIgnoreCase(name)
					? Collections.enumeration(Collections.singletonList(requestId))
					: super.getHeaders(name);
		}

		@Override
		public Enumeration<String> getHeaderNames() {
			Set<String> names = new LinkedHashSet<>(Collections.list(super.getHeaderNames()));
			names.removeIf(HeaderNames.REQUEST_ID::equalsIgnoreCase);
			names.add(HeaderNames.REQUEST_ID);
			return Collections.enumeration(names);
		}
	}
}
