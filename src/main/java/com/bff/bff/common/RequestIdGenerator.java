package com.bff.bff.common;

import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Generates a short request ID: "req-" + 8 characters, e.g. "req-4f92a1bc".
 * A full UUID is too long for every log line.
 */
@Component
public class RequestIdGenerator {

	private static final String PREFIX = "req-";
	private static final int SUFFIX_LENGTH = 8;

	// An ID from the browser ends up in the logs, so allow only safe characters
	// (no line breaks, so nobody can inject fake log lines).
	private static final Pattern VALID_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

	/**
	 * Creates a new ID like "req-4f92a1bc": a random UUID without dashes, cut to 8 characters.
	 */
	public String generate() {
		return PREFIX + UUID.randomUUID().toString().replace("-", "").substring(0, SUFFIX_LENGTH);
	}

	/**
	 * True if an ID sent by the browser is safe to use (not null, only A-Z a-z 0-9 _ -, up to 64 chars).
	 * Anything else is thrown away and replaced by generate().
	 */
	public boolean isValid(String requestId) {
		return requestId != null && VALID_ID.matcher(requestId).matches();
	}
}
