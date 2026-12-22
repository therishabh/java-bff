package com.bff.bff.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.bff.bff.common.ErrorResponse;

/**
 * Turns every exception into the same ErrorResponse body for the frontend.
 * Extends ResponseEntityExceptionHandler so Spring's own errors (404, 405, 415, bad JSON...)
 * keep their correct status and only get the common body format.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	/**
	 * Safety net for anything we did not expect (a bug...).
	 * Spring's own exceptions (404, 405, 415...) do not come here, they go to handleExceptionInternal.
	 */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
		log.error("Unexpected error", ex);
		// Never send exception details to the browser
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong");
	}

	/**
	 * Spring MVC's own exceptions (404, 405, 413, 415, unreadable JSON...) land here.
	 * The status stays what Spring decided, we only replace the body with ErrorResponse.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		ErrorResponse errorResponse = ErrorResponse.of(statusCode.value(), reasonOf(statusCode));
		return new ResponseEntity<>(errorResponse, headers, statusCode);
	}

	// Small helper: same status code in the response and in the body
	private ResponseEntity<ErrorResponse> build(HttpStatusCode status, String message) {
		return ResponseEntity.status(status).body(ErrorResponse.of(status.value(), message));
	}

	// Text for a status code, e.g. 415 -> "Unsupported Media Type"
	private String reasonOf(HttpStatusCode status) {
		HttpStatus httpStatus = HttpStatus.resolve(status.value());
		return httpStatus != null ? httpStatus.getReasonPhrase() : "Error";
	}
}
