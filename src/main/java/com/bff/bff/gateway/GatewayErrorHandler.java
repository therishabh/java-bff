package com.bff.bff.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

import com.bff.bff.common.ErrorResponse;
import com.bff.bff.exception.Timeouts;

/**
 * When the gateway cannot reach a microservice (connection refused) or the microservice is too slow,
 * Gateway throws ResourceAccessException. Without this class the generic handler in GlobalExceptionHandler
 * would answer 500 "Something went wrong". Here it becomes what the frontend expects:
 *   - microservice too slow   -> 504
 *   - microservice unreachable -> 502
 * Same ErrorResponse body as GlobalExceptionHandler.
 *
 * Runs before GlobalExceptionHandler (HIGHEST_PRECEDENCE), because that one has a catch-all handler.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(GatewayErrorHandler.class);

	@ExceptionHandler(ResourceAccessException.class)
	public ResponseEntity<ErrorResponse> handleServiceProblem(ResourceAccessException ex) {
		boolean timeout = Timeouts.isTimeout(ex);
		HttpStatus status = timeout ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.BAD_GATEWAY;
		// Log only the kind of failure, not the exception message: it contains the internal service URL.
		log.error("Gateway call to a microservice failed: {}", timeout ? "timed out" : "unreachable");
		return ResponseEntity.status(status).body(ErrorResponse.of(status.value(),
				timeout ? "Service did not respond in time" : "Service is unavailable"));
	}
}
