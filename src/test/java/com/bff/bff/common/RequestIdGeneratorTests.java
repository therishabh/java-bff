package com.bff.bff.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Plain unit tests (no Spring): what counts as a valid request id, and the shape of a generated one. */
class RequestIdGeneratorTests {

	private final RequestIdGenerator generator = new RequestIdGenerator();

	@Test
	void generatesShortIdWithReqPrefix() {
		String id = generator.generate();

		assertThat(id).matches("req-[A-Za-z0-9]{8}");
		assertThat(generator.isValid(id)).isTrue();
	}

	@Test
	void generatedIdsAreDifferent() {
		assertThat(generator.generate()).isNotEqualTo(generator.generate());
	}

	@Test
	void acceptsNormalIdsUpTo64Characters() {
		assertThat(generator.isValid("req-4f92")).isTrue();
		assertThat(generator.isValid("a".repeat(64))).isTrue();
	}

	@Test
	void rejectsEmptyTooLongAndUnsafeIds() {
		assertThat(generator.isValid(null)).isFalse();
		assertThat(generator.isValid("")).isFalse();
		assertThat(generator.isValid("a".repeat(65))).isFalse();
		assertThat(generator.isValid("bad id")).isFalse();
		assertThat(generator.isValid("x\r\nSet-Cookie: a=b")).isFalse();
	}
}
