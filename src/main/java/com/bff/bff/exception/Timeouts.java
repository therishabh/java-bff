package com.bff.bff.exception;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

/**
 * Helper to tell "the other service was too slow" apart from "the other service is unreachable".
 * Used by GatewayErrorHandler to choose between 504 and 502.
 */
public final class Timeouts {

	private Timeouts() {
	}

	/**
	 * True if the error, or any error inside it (its cause chain), is a timeout.
	 * RestClient wraps the real timeout inside another exception, so one level is not enough.
	 */
	public static boolean isTimeout(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
				return true;
			}
		}
		return false;
	}
}
