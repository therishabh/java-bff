package com.bff.bff.gateway;

import java.util.function.Function;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.ServerRequest;

/**
 * Tells the rate limiter WHO a client is. All requests with the same key share one counter.
 * Right now the key is the IP address, because there is no login yet.
 *
 * Auth later (team lead): change this to the user id or session id, so one user cannot use
 * up the limit of another user who sits behind the same office IP.
 * Behind a load balancer the IP seen here is the load balancer's IP unless forwarded headers are configured.
 */
@Configuration
public class GatewayKeyResolver {

	/** Bean name "ipKeyResolver" is referenced from application.properties. */
	@Bean
	public Function<ServerRequest, String> ipKeyResolver() {
		return request -> request.servletRequest().getRemoteAddr();
	}
}
