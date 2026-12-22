package com.bff.bff.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the anti-forgery and origin check, read from "bff.security" in application.properties.
 *
 * @param antiForgeryHeader name of the custom header every /api call must carry (document.md section 6.2).
 *                          A browser cannot add a custom header to a request sent from another site
 *                          without a CORS preflight, and the BFF does not allow cross-site calls. So a
 *                          forged request from another site cannot carry it. Default: X-Requested-By.
 * @param allowedOrigins    origins that may call the BFF, for example "https://app.example.com".
 *                          If the list is empty, every request that has an Origin header is rejected.
 */
@ConfigurationProperties(prefix = "bff.security")
public record SecurityProperties(String antiForgeryHeader, List<String> allowedOrigins) {

	public SecurityProperties {
		antiForgeryHeader = (antiForgeryHeader == null || antiForgeryHeader.isBlank()) ? "X-Requested-By" : antiForgeryHeader;
		allowedOrigins = allowedOrigins == null ? List.of() : allowedOrigins;
	}
}
