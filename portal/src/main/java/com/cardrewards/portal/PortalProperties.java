package com.cardrewards.portal;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "portal")
public record PortalProperties(String apiUrl, String authUrl, String authInternalUrl, String clientSecret) {
}
