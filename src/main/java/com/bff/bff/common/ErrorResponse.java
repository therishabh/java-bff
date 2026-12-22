package com.bff.bff.common;

import org.slf4j.MDC;

/**
 * Body returned to the frontend when a request fails.
 * requestId is included so a user or developer can find the request in the backend logs.
 */
public record ErrorResponse(int status, String message, String requestId) {

	/**
	 * Builds the error body for the current request. The request ID is taken from the MDC,
	 * where RequestIdFilter put it, so callers never pass it by hand.
	 */
	public static ErrorResponse of(int status, String message) {
		return new ErrorResponse(status, message, MDC.get(HeaderNames.MDC_REQUEST_ID));
	}
}
