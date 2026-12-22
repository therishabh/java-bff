package com.bff.bff.gateway;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The route table, read from "bff.gateway.routes" in application.properties.
 * One entry = one microservice. Adding a microservice means adding one entry, no Java code.
 *
 * @param routes all routes; empty when nothing is configured (for example without profile "gateway")
 */
@ConfigurationProperties(prefix = "bff.gateway")
public record GatewayRoutesProperties(List<Route> routes) {

	public GatewayRoutesProperties {
		routes = routes == null ? List.of() : routes;
	}

	/**
	 * One microservice route.
	 *
	 * @param id        a name used in logs, for example "orders"
	 * @param path      what the frontend calls, for example "/api/orders/**". Only these paths are forwarded.
	 * @param methods   optional. Allowed HTTP methods, for example [POST]. If missing, all methods are allowed.
	 * @param url       base URL of the microservice, for example "http://orders-service:8081"
	 * @param pathPrefix optional. Put in front of the path after "/api" is removed, for a microservice that
	 *                  lives under a base path. With "/api/v1": /api/orders/5 -> /api/v1/orders/5. If missing, nothing is added.
	 * @param rateLimit optional. If missing, the route has no rate limit.
	 */
	public record Route(String id, String path, List<String> methods, String url, String pathPrefix,
			RateLimit rateLimit) {

		public Route {
			methods = methods == null ? List.of() : methods;
		}
	}

	/**
	 * @param capacity how many requests are allowed in one period for one client
	 * @param period   the length of the period, for example 1m
	 */
	public record RateLimit(long capacity, Duration period) {
	}
}
