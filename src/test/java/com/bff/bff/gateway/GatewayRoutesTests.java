package com.bff.bff.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

/**
 * Behaviour of the config-driven gateway routes, with a fake microservice (WireMock).
 * The route "orders" and the route "logs" point to WireMock, the route "dead" to a port nobody listens on.
 */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		// A slow microservice must give 504 quickly in the test.
		"spring.http.clients.read-timeout=500ms"
})
class GatewayRoutesTests {

	@RegisterExtension
	static WireMockExtension orders = WireMockExtension.newInstance()
			.options(WireMockConfiguration.options().dynamicPort()).build();

	@DynamicPropertySource
	static void routes(DynamicPropertyRegistry registry) {
		registry.add("bff.gateway.routes[0].id", () -> "orders");
		registry.add("bff.gateway.routes[0].path", () -> "/api/orders/**");
		registry.add("bff.gateway.routes[0].url", orders::baseUrl);
		registry.add("bff.gateway.routes[0].rate-limit.capacity", () -> "1000");
		registry.add("bff.gateway.routes[0].rate-limit.period", () -> "1m");
		registry.add("bff.gateway.routes[1].id", () -> "dead");
		registry.add("bff.gateway.routes[1].path", () -> "/api/dead/**");
		registry.add("bff.gateway.routes[1].url", () -> "http://localhost:1");
		// The logging service route: only POST is allowed.
		registry.add("bff.gateway.routes[2].id", () -> "logs");
		registry.add("bff.gateway.routes[2].path", () -> "/api/logs");
		registry.add("bff.gateway.routes[2].methods[0]", () -> "POST");
		registry.add("bff.gateway.routes[2].url", orders::baseUrl);
		// A microservice under a base path: /api/payment/9 must arrive as /api/v1/payment/9.
		registry.add("bff.gateway.routes[3].id", () -> "payment");
		registry.add("bff.gateway.routes[3].path", () -> "/api/payment/**");
		registry.add("bff.gateway.routes[3].url", orders::baseUrl);
		registry.add("bff.gateway.routes[3].path-prefix", () -> "/api/v1");
	}

	@org.springframework.boot.test.web.server.LocalServerPort
	private int port;

	@Autowired
	private TestRestTemplate rest;

	@BeforeEach
	void resetStubs() {
		orders.resetAll();
	}

	private ResponseEntity<String> call(HttpMethod method, String path, String body, HttpHeaders headers) {
		HttpHeaders h = new HttpHeaders();
		h.addAll(headers);
		h.set("X-Requested-By", "test"); // every /api call needs the anti-forgery header
		if (body != null) {
			h.setContentType(MediaType.APPLICATION_JSON);
		}
		return rest.exchange(path, method, new HttpEntity<>(body, h), String.class);
	}

	private ResponseEntity<String> callGet(String path) {
		return call(HttpMethod.GET, path, null, new HttpHeaders());
	}

	@Test
	void addsPathPrefixOfTheRoute() {
		orders.stubFor(get(urlEqualTo("/api/v1/payment/9")).willReturn(aResponse().withStatus(200).withBody("paid")));

		ResponseEntity<String> response = callGet("/api/payment/9");

		assertThat(response.getStatusCode().value()).isEqualTo(200);
		assertThat(response.getBody()).isEqualTo("paid");
	}

	@Test
	void forwardsGetAndRemovesApiPrefix() {
		orders.stubFor(get(urlEqualTo("/orders/1")).willReturn(aResponse().withStatus(200)
				.withHeader("Content-Type", "application/json").withBody("{\"id\":1}")));

		ResponseEntity<String> response = callGet("/api/orders/1");

		assertThat(response.getStatusCode().value()).isEqualTo(200);
		assertThat(response.getBody()).isEqualTo("{\"id\":1}");
		orders.verify(getRequestedFor(urlEqualTo("/orders/1")));
	}

	@Test
	void forwardsQueryStringAndPostBodyUnchanged() {
		orders.stubFor(post(urlEqualTo("/orders?dryRun=true")).willReturn(aResponse().withStatus(201).withBody("ok")));
		String body = "{\"customerName\":\"Kiran\",\"quantity\":2}";

		ResponseEntity<String> response = call(HttpMethod.POST, "/api/orders?dryRun=true", body, new HttpHeaders());

		assertThat(response.getStatusCode().value()).isEqualTo(201);
		orders.verify(postRequestedFor(urlEqualTo("/orders?dryRun=true")).withRequestBody(equalTo(body)));
	}

	@Test
	void passesThrough4xxWithItsBody() {
		orders.stubFor(get(urlEqualTo("/orders/9")).willReturn(aResponse().withStatus(404)
				.withHeader("Content-Type", "application/json").withBody("{\"error\":\"Order 9 not found\"}")));

		ResponseEntity<String> response = callGet("/api/orders/9");

		assertThat(response.getStatusCode().value()).isEqualTo(404);
		assertThat(response.getBody()).isEqualTo("{\"error\":\"Order 9 not found\"}");
	}

	@Test
	void turns5xxInto502AndHidesTheMicroserviceBody() {
		orders.stubFor(get(urlEqualTo("/orders/boom")).willReturn(aResponse().withStatus(500)
				.withBody("java.lang.NullPointerException at com.secret.InternalClass")));

		ResponseEntity<String> response = callGet("/api/orders/boom");

		assertThat(response.getStatusCode().value()).isEqualTo(502);
		assertThat(response.getBody()).contains("Service failed to process the request").contains("requestId");
		assertThat(response.getBody()).doesNotContain("secret").doesNotContain("NullPointerException");
	}

	@Test
	void neverForwardsCookieOrAuthorizationToTheMicroservice() {
		orders.stubFor(get(urlEqualTo("/orders/1")).willReturn(aResponse().withStatus(200)));
		HttpHeaders headers = new HttpHeaders();
		headers.add("Cookie", "session=secret123");
		headers.add("Authorization", "Bearer evil-token");

		call(HttpMethod.GET, "/api/orders/1", null, headers);

		orders.verify(getRequestedFor(urlEqualTo("/orders/1")).withoutHeader("Cookie").withoutHeader("Authorization"));
	}

	@Test
	void removesSetCookieFromTheMicroserviceResponse() {
		orders.stubFor(get(urlEqualTo("/orders/1")).willReturn(aResponse().withStatus(200)
				.withHeader("Set-Cookie", "tracker=abc").withBody("{}")));

		ResponseEntity<String> response = callGet("/api/orders/1");

		assertThat(response.getHeaders().containsHeader("Set-Cookie")).isFalse();
	}

	@Test
	void forwardsTheRequestIdTheBffDecidedOn() {
		orders.stubFor(get(urlEqualTo("/orders/1")).willReturn(aResponse().withStatus(200)));

		// 1) browser sends none: BFF generates one, response and microservice see the same value
		ResponseEntity<String> generated = callGet("/api/orders/1");
		String id = generated.getHeaders().getFirst("X-Request-ID");
		assertThat(id).startsWith("req-");
		orders.verify(getRequestedFor(urlEqualTo("/orders/1")).withHeader("X-Request-ID", equalTo(id)));

		// 2) browser sends a valid one: it is kept and forwarded
		orders.resetRequests();
		HttpHeaders valid = new HttpHeaders();
		valid.add("X-Request-ID", "req-mine1");
		ResponseEntity<String> kept = call(HttpMethod.GET, "/api/orders/1", null, valid);
		assertThat(kept.getHeaders().getFirst("X-Request-ID")).isEqualTo("req-mine1");
		orders.verify(getRequestedFor(urlEqualTo("/orders/1")).withHeader("X-Request-ID", equalTo("req-mine1")));

		// 3) browser sends garbage: BFF replaces it, the garbage never reaches the microservice
		orders.resetRequests();
		HttpHeaders bad = new HttpHeaders();
		bad.add("X-Request-ID", "bad id;{}");
		ResponseEntity<String> replaced = call(HttpMethod.GET, "/api/orders/1", null, bad);
		String newId = replaced.getHeaders().getFirst("X-Request-ID");
		assertThat(newId).startsWith("req-").isNotEqualTo("bad id;{}");
		orders.verify(getRequestedFor(urlEqualTo("/orders/1")).withHeader("X-Request-ID", equalTo(newId)));
	}

	@Test
	void pathThatIsNotInTheRouteTableGives404WithErrorBody() {
		ResponseEntity<String> response = callGet("/api/other/1");

		assertThat(response.getStatusCode().value()).isEqualTo(404);
		assertThat(response.getBody()).contains("\"status\":404").contains("requestId");
		assertThat(orders.getAllServeEvents()).isEmpty();
	}

	@Test
	void slowMicroserviceGives504() throws Exception {
		orders.stubFor(get(urlEqualTo("/orders/slow")).willReturn(aResponse().withStatus(200).withFixedDelay(2000)));

		// A plain Java HttpClient with a long timeout is used here: the test client of Spring Boot would
		// give up after the same 500ms as the BFF, and we want to see the BFF's own 504 answer.
		java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient().send(
				java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost:" + port + "/api/orders/slow"))
						.header("X-Requested-By", "test").timeout(java.time.Duration.ofSeconds(10)).build(),
				java.net.http.HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(504);
		assertThat(response.body()).contains("Service did not respond in time").contains("requestId");
	}

	@Test
	void unreachableMicroserviceGives502() {
		ResponseEntity<String> response = callGet("/api/dead/anything");

		assertThat(response.getStatusCode().value()).isEqualTo(502);
		assertThat(response.getBody()).contains("Service is unavailable").contains("requestId");
	}

	@Test
	void tooLargeRequestBodyGives413AndIsNotForwarded() {
		String big = "{\"customerName\":\"" + "a".repeat(300_000) + "\"}";

		ResponseEntity<String> response = call(HttpMethod.POST, "/api/orders", big, new HttpHeaders());

		assertThat(response.getStatusCode().value()).isEqualTo(413);
		assertThat(orders.getAllServeEvents()).isEmpty();
	}

	// ---- the "logs" route: browser log batches go to the logging service ----

	private static final String BATCH = "{\"schemaVersion\":1,\"events\":[{\"eventName\":\"save_failed\"}]}";

	@Test
	void forwardsLogBatchUnchangedToTheLoggingServicePath() {
		orders.stubFor(post(urlEqualTo("/logs")).willReturn(aResponse().withStatus(204)));
		HttpHeaders headers = new HttpHeaders();
		headers.add("Cookie", "SESSION=secret");

		ResponseEntity<String> response = call(HttpMethod.POST, "/api/logs", BATCH, headers);

		assertThat(response.getStatusCode().value()).isEqualTo(204);
		assertThat(response.getHeaders().getFirst("X-Request-ID")).startsWith("req-");
		orders.verify(postRequestedFor(urlEqualTo("/logs")).withRequestBody(equalTo(BATCH))
				.withHeader("X-Request-ID", equalTo(response.getHeaders().getFirst("X-Request-ID")))
				.withoutHeader("Cookie"));
	}

	@Test
	void passesThroughTheLoggingServiceAnswers400And401WithTheirBody() {
		orders.stubFor(post(urlEqualTo("/logs")).willReturn(aResponse().withStatus(400)
				.withHeader("Content-Type", "application/json").withBody("{\"message\":\"bad batch\"}")));
		ResponseEntity<String> bad = call(HttpMethod.POST, "/api/logs", BATCH, new HttpHeaders());
		assertThat(bad.getStatusCode().value()).isEqualTo(400);
		assertThat(bad.getBody()).isEqualTo("{\"message\":\"bad batch\"}");

		orders.stubFor(post(urlEqualTo("/logs")).willReturn(aResponse().withStatus(401)
				.withHeader("Content-Type", "application/json").withBody("{\"message\":\"no jwt\"}")));
		ResponseEntity<String> unauthorized = call(HttpMethod.POST, "/api/logs", BATCH, new HttpHeaders());
		assertThat(unauthorized.getStatusCode().value()).isEqualTo(401);
		assertThat(unauthorized.getBody()).isEqualTo("{\"message\":\"no jwt\"}");
	}

	@Test
	void passesThroughTheLoggingService429WithRetryAfter() {
		orders.stubFor(post(urlEqualTo("/logs")).willReturn(aResponse().withStatus(429)
				.withHeader("Retry-After", "30").withHeader("Content-Type", "application/json").withBody("{\"message\":\"slow down\"}")));

		ResponseEntity<String> response = call(HttpMethod.POST, "/api/logs", BATCH, new HttpHeaders());

		assertThat(response.getStatusCode().value()).isEqualTo(429);
		assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("30");
		assertThat(response.getBody()).isEqualTo("{\"message\":\"slow down\"}");
	}

	@Test
	void loggingService500Becomes502() {
		orders.stubFor(post(urlEqualTo("/logs")).willReturn(aResponse().withStatus(500).withBody("internal details")));

		ResponseEntity<String> response = call(HttpMethod.POST, "/api/logs", BATCH, new HttpHeaders());

		assertThat(response.getStatusCode().value()).isEqualTo(502);
		assertThat(response.getBody()).doesNotContain("internal details");
	}

	@Test
	void logsRouteOnlyAllowsPostAndOtherMethodsAreNotForwarded() {
		ResponseEntity<String> response = callGet("/api/logs");

		assertThat(response.getStatusCode().value()).isEqualTo(404);
		assertThat(orders.getAllServeEvents()).isEmpty();
	}
}
