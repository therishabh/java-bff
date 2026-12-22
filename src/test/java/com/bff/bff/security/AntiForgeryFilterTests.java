package com.bff.bff.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * The anti-forgery header and origin check on /api. No microservice is needed:
 * a call that passes the filter reaches the router and ends in 404 (no route "/api/nothing"),
 * a call that fails the filter ends in 403. So 403 versus 404 shows which side of the filter we are on.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AntiForgeryFilterTests {

	private static final String ALLOWED_ORIGIN = "http://localhost:4200"; // from application.properties

	@Autowired
	private TestRestTemplate rest;

	private ResponseEntity<String> call(HttpMethod method, String path, String headerName, String headerValue, String origin) {
		HttpHeaders headers = new HttpHeaders();
		if (headerName != null) {
			headers.set(headerName, headerValue);
		}
		if (origin != null) {
			headers.set("Origin", origin);
		}
		return rest.exchange(path, method, new HttpEntity<>(headers), String.class);
	}

	@Test
	void rejectsApiCallWithoutTheAntiForgeryHeader() {
		ResponseEntity<String> response = call(HttpMethod.POST, "/api/nothing", null, null, ALLOWED_ORIGIN);

		assertThat(response.getStatusCode().value()).isEqualTo(403);
		assertThat(response.getBody()).contains("\"status\":403").contains("Missing X-Requested-By header").contains("requestId");
		assertThat(response.getHeaders().getFirst("X-Request-ID")).startsWith("req-");
	}

	@Test
	void rejectsBlankAntiForgeryHeader() {
		ResponseEntity<String> response = call(HttpMethod.GET, "/api/nothing", "X-Requested-By", " ", null);

		assertThat(response.getStatusCode().value()).isEqualTo(403);
	}

	@Test
	void rejectsOriginThatIsNotAllowedEvenWithTheHeader() {
		ResponseEntity<String> response = call(HttpMethod.POST, "/api/nothing", "X-Requested-By", "x", "https://evil.example.com");

		assertThat(response.getStatusCode().value()).isEqualTo(403);
		assertThat(response.getBody()).contains("Origin is not allowed");
	}

	@Test
	void letsAllowedOriginWithHeaderPass() {
		ResponseEntity<String> response = call(HttpMethod.POST, "/api/nothing", "X-Requested-By", "x", ALLOWED_ORIGIN);

		assertThat(response.getStatusCode().value()).isEqualTo(404); // passed the filter, no such route
	}

	@Test
	void letsCallWithoutOriginPassWhenTheHeaderIsThere() {
		ResponseEntity<String> response = call(HttpMethod.GET, "/api/nothing", "X-Requested-By", "x", null);

		assertThat(response.getStatusCode().value()).isEqualTo(404);
	}

	@Test
	void doesNotCheckPathsOutsideApi() {
		ResponseEntity<String> response = call(HttpMethod.GET, "/nahi-hai", null, null, "https://evil.example.com");

		assertThat(response.getStatusCode().value()).isEqualTo(404);
	}

	@Test
	void doesNotTreatApiLookalikePathsAsApi() {
		ResponseEntity<String> response = call(HttpMethod.GET, "/apix/test", null, null, null);

		assertThat(response.getStatusCode().value()).isEqualTo(404);
	}
}
