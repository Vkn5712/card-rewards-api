package com.cardrewards.portal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Calls card-api with the logged-in person's access token, renewing it when it has expired. */
@Component
public class CardApi {

    public record Card(Long id, String ownerId, String holderName, String maskedNumber, BigDecimal creditLimit,
                       BigDecimal availableCredit, String status, long rewardPoints) {
    }

    public record Page<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    private final RestClient http;

    CardApi(RestClient.Builder builder, OAuth2AuthorizedClientManager tokenManager, PortalProperties properties) {
        OAuth2ClientHttpRequestInterceptor accessToken = new OAuth2ClientHttpRequestInterceptor(tokenManager);
        accessToken.setClientRegistrationIdResolver(request -> SecurityConfig.CLIENT);
        this.http = builder.baseUrl(properties.apiUrl())
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(HttpClientSettings.defaults()
                        .withTimeouts(java.time.Duration.ofSeconds(2), java.time.Duration.ofSeconds(10))))
                .requestInterceptor(accessToken)
                .build();
    }

    Page<Card> cards(int page) {
        return http.get().uri("/api/cards?page={page}", page).retrieve().body(new ParameterizedTypeReference<>() { });
    }

    Card card(long id) {
        return http.get().uri("/api/cards/{id}", id).retrieve().body(Card.class);
    }

    /** Passed on to the page as it is. Values are filled into the template, so they cannot change the path. */
    JsonNode get(String uriTemplate, Map<String, ?> values) {
        return http.get().uri(uriTemplate, values).retrieve().body(JsonNode.class);
    }

    JsonNode send(HttpMethod method, String uriTemplate, Map<String, ?> values, Object body) {
        RestClient.RequestBodySpec request = http.method(method).uri(uriTemplate, values);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return request.retrieve().body(JsonNode.class);
    }
}
