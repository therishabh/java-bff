package com.bff.bff.gateway;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.prefixPath;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.removeRequestHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.requestSize;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.stripPrefix;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.filter.Bucket4jFilterFunctions.rateLimit;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;

import java.time.Duration;
import java.util.function.Function;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.Assert;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import com.bff.bff.common.ErrorResponse;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.github.bucket4j.caffeine.CaffeineProxyManager;
import io.github.bucket4j.distributed.proxy.AsyncProxyManager;
import io.github.bucket4j.distributed.remote.RemoteBucketState;

/**
 * Turns the route table (GatewayRoutesProperties) into Spring Cloud Gateway routes.
 * Why Java and not pure YAML: in this Gateway version the rate limit key resolver
 * can only be set from Java, not from properties. So the YAML holds the facts
 * (path, url, limit) and this class applies the same filters to every route.
 *
 * Every route gets, in this order:
 *   1. size limit for the request body
 *   2. strip the "/api" prefix  (/api/orders/1 -> /orders/1), then add the route's optional path-prefix (-> /api/v1/orders/1)
 *   3. remove Cookie and Authorization from the request (the browser's credentials never reach a microservice)
 *   4. forward to the microservice (Gateway's "http()" proxy)
 *   5. remove Set-Cookie from the response (a microservice must not set cookies in the browser)
 *      and replace a 5xx answer with our own 502 (see removeSetCookie and hideServerErrors)
 *   6. optional rate limit
 *
 * Auth later (team lead): the step "add the BFF's own short-lived JWT as the Authorization header"
 * goes here, once for all routes, right after step 3. Also the "is this user logged in" check
 * happens before any route (in the security filter chain), so it needs no change here.
 */
@Configuration
public class GatewayRoutesConfig {

	/** Maximum request body size forwarded to a microservice. */
	private static final String MAX_BODY_SIZE = "256KB";

	/** Builds one Gateway route per entry of bff.gateway.routes and joins them into one router. */
	@Bean
	public RouterFunction<ServerResponse> bffGatewayRoutes(GatewayRoutesProperties properties,
			Function<ServerRequest, String> ipKeyResolver) {

		RouterFunction<ServerResponse> all = null;
		for (GatewayRoutesProperties.Route r : properties.routes()) {
			// Fail at startup with a clear message instead of a confusing error later.
			Assert.hasText(r.id(), "bff.gateway.routes: every route needs an id");
			Assert.hasText(r.path(), "bff.gateway.routes: route '" + r.id() + "' needs a path");
			Assert.hasText(r.url(), "bff.gateway.routes: route '" + r.id() + "' needs a url");
			RouterFunctions.Builder builder = route(r.id())
					.route(matching(r), http())
					.before(requestSize(MAX_BODY_SIZE))
					.before(stripPrefix(1))
					.before(removeRequestHeader("Cookie"))
					.before(removeRequestHeader("Authorization"))
					.before(uri(r.url()))
					.after(GatewayRoutesConfig::removeSetCookie)
					.after(GatewayRoutesConfig::hideServerErrors);

			// Microservice under a base path (for example /api/v1): add it after "/api" was stripped.
			if (r.pathPrefix() != null && !r.pathPrefix().isBlank()) {
				builder.before(prefixPath(r.pathPrefix()));
			}
			if (r.rateLimit() != null) {
				builder.filter(rateLimit(c -> c
						.setCapacity(r.rateLimit().capacity())
						.setPeriod(r.rateLimit().period())
						.setKeyResolver(ipKeyResolver)));
			}
			RouterFunction<ServerResponse> built = builder.build();
			all = (all == null) ? built : all.and(built);
		}
		// No routes configured: return a router that matches nothing.
		return all != null ? all : RouterFunctions.route().build();
	}

	/** The route's path, and its HTTP methods if the route lists some (other methods then give 404). */
	private static RequestPredicate matching(GatewayRoutesProperties.Route route) {
		RequestPredicate predicate = RequestPredicates.path(route.path());
		if (!route.methods().isEmpty()) {
			HttpMethod[] methods = route.methods().stream().map(HttpMethod::valueOf).toArray(HttpMethod[]::new);
			predicate = predicate.and(RequestPredicates.methods(methods));
		}
		return predicate;
	}

	/**
	 * A microservice must not set cookies in the browser through the BFF, so Set-Cookie is removed.
	 * Gateway's own removeResponseHeader is not used on purpose: responses created by the BFF itself
	 * (429 from the rate limiter, our 502) have read-only headers and removing from them throws an error.
	 * Those responses never contain Set-Cookie, so we only remove when it is really there.
	 */
	private static ServerResponse removeSetCookie(ServerRequest request, ServerResponse response) {
		if (response.headers().containsHeader(HttpHeaders.SET_COOKIE)) {
			response.headers().remove(HttpHeaders.SET_COOKIE);
		}
		return response;
	}

	/**
	 * Microservice answered 5xx: its body can contain internal details (stack traces, class names),
	 * so the frontend gets our standard 502 instead. 2xx and 4xx pass through unchanged
	 * (a 4xx message such as "customerName is required" is meant for the caller).
	 */
	private static ServerResponse hideServerErrors(ServerRequest request, ServerResponse response) {
		if (!response.statusCode().is5xxServerError()) {
			return response;
		}
		return ServerResponse.status(HttpStatus.BAD_GATEWAY)
				.contentType(MediaType.APPLICATION_JSON)
				.body(ErrorResponse.of(HttpStatus.BAD_GATEWAY.value(), "Service failed to process the request"));
	}

	/**
	 * Where the rate limit counters are kept. Caffeine = in memory of this one BFF instance.
	 * With several BFF instances every instance would count on its own, so the limit becomes
	 * (limit x number of instances). For production use a shared store (Redis) here instead.
	 */
	@Bean
	public AsyncProxyManager<String> rateLimitProxyManager() {
		Caffeine<String, RemoteBucketState> cache = (Caffeine) Caffeine.newBuilder().maximumSize(10_000);
		return new CaffeineProxyManager<>(cache, Duration.ofMinutes(10)).asAsync();
	}
}
