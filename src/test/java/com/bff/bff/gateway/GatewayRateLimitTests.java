package com.bff.bff.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

/** Rate limit of a gateway route. Capacity is 3 per minute, so the 4th call must be rejected. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRateLimitTests {

	@RegisterExtension
	static WireMockExtension orders = WireMockExtension.newInstance()
			.options(WireMockConfiguration.options().dynamicPort()).build();

	@DynamicPropertySource
	static void routes(DynamicPropertyRegistry registry) {
		registry.add("bff.gateway.routes[0].id", () -> "orders");
		registry.add("bff.gateway.routes[0].path", () -> "/api/orders/**");
		registry.add("bff.gateway.routes[0].url", orders::baseUrl);
		registry.add("bff.gateway.routes[0].rate-limit.capacity", () -> "3");
		registry.add("bff.gateway.routes[0].rate-limit.period", () -> "1m");
	}

	@Autowired
	private TestRestTemplate rest;

	@Test
	void rejectsTheCallAfterTheLimitAndDoesNotForwardIt() {
		orders.stubFor(get(urlEqualTo("/orders/1")).willReturn(aResponse().withStatus(200).withBody("{}")));

		for (int i = 0; i < 3; i++) {
			ResponseEntity<String> ok = call();
			assertThat(ok.getStatusCode().value()).as("call " + (i + 1)).isEqualTo(200);
		}
		ResponseEntity<String> limited = call();

		assertThat(limited.getStatusCode().value()).isEqualTo(429);
		assertThat(limited.getHeaders().getFirst("X-Request-ID")).startsWith("req-");
		assertThat(orders.getAllServeEvents()).hasSize(3);
	}

	/** GET /api/orders/1 with the anti-forgery header every /api call needs. */
	private ResponseEntity<String> call() {
		HttpHeaders headers = new HttpHeaders();
		headers.set("X-Requested-By", "test");
		return rest.exchange("/api/orders/1", HttpMethod.GET, new HttpEntity<>(headers), String.class);
	}
}
