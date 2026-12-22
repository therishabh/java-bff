package com.bff.bff.common;

/**
 * Header and MDC key names in one place to avoid typos.
 */
public final class HeaderNames {

	// HTTP header that carries the request ID: browser -> BFF -> microservices, and back in the response
	public static final String REQUEST_ID = "X-Request-ID";

	// Key under which the request ID is stored in the MDC (the per-thread map the logger reads).
	// Same key is used in logging.pattern.level (application.properties), so every log line shows it.
	public static final String MDC_REQUEST_ID = "requestId";

	// Only constants here, nobody should create an object of this class
	private HeaderNames() {
	}
}
