package io.github.debajdutta.orderservice.inventory;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

/**
 * The HTTP client for inventory-service, carrying <b>order-service's own</b> access token (OAuth2 Client Credentials).
 * <p>
 * Whose token, and why: the call is made by order-service as a service ("is this in stock?"), not on behalf of the
 * user, so it uses a token issued to the client {@code order-service} with scope {@code inventory.read} and
 * {@code aud = inventory-service}. Forwarding the user's token instead would fail (its audience is order-service) and
 * would be wrong: downstream services would accept tokens never meant for them (see the "Audience" section of the
 * auth-server README). Acting for the user downstream is token exchange (RFC 8693), not built here.
 * <p>
 * How a call gets its token:
 * <pre>
 *   RestClient call
 *     -&gt; {@link OAuth2ClientHttpRequestInterceptor}: asks the manager for the "inventory" client's token
 *       -&gt; {@link AuthorizedClientServiceOAuth2AuthorizedClientManager}: a cached token that is still valid, or a new
 *          one from the auth-server (POST /oauth2/token, grant_type=client_credentials, HTTP Basic with the secret)
 *     -&gt; adds "Authorization: Bearer &lt;token&gt;", sends the request
 * </pre>
 * <ul>
 *   <li><b>One token for the whole service, cached:</b> the manager keys tokens by (registration, principal). The
 *       principal is fixed to {@code order-service} ({@link #SERVICE_PRINCIPAL}); the interceptor's default would be
 *       the signed-in user, which would fetch one token per user. Spring's default manager is also user- and
 *       request-bound, hence this one. A token is reused until shortly before it expires (60 s clock skew), so with
 *       5-minute tokens the auth-server sees about one token request every 4 minutes, however many orders.</li>
 *   <li><b>A rejected token is dropped:</b> if inventory-service answers 401/403 with a Bearer error, the failure
 *       handler removes the cached token, so the next call fetches a new one.</li>
 *   <li><b>Timeouts on both calls</b> (token and stock): a hanging dependency must not hang order creation.</li>
 *   <li><b>No startup dependency:</b> the token endpoint is configured directly
 *       ({@code spring.security.oauth2.client.provider.auth-server.token-uri}), not discovered, so order-service starts
 *       even when the auth-server is down.</li>
 * </ul>
 * The client secret comes from {@code ORDER_SERVICE_CLIENT_SECRET} ({@code .env.local}); it is never logged.
 */
@Configuration
@EnableConfigurationProperties(InventoryProperties.class)
class InventoryClientConfig {

    /** Whom the service's token is stored under: the service itself, never a user. */
    static final Authentication SERVICE_PRINCIPAL = UsernamePasswordAuthenticationToken.unauthenticated("order-service", null);

    @Bean
    OAuth2AuthorizedClientManager inventoryAuthorizedClientManager(ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService authorizedClients, InventoryProperties properties) {
        RestClientClientCredentialsTokenResponseClient tokenClient = new RestClientClientCredentialsTokenResponseClient();
        // Same converters and error handler as Spring's default token client, plus our timeouts
        tokenClient.setRestClient(RestClient.builder()
                .requestFactory(requestFactory(properties))
                .configureMessageConverters(converters -> {
                    converters.addCustomConverter(new FormHttpMessageConverter());
                    converters.addCustomConverter(new OAuth2AccessTokenResponseHttpMessageConverter());
                })
                .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                .build());
        AuthorizedClientServiceOAuth2AuthorizedClientManager manager =
                new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, authorizedClients);
        manager.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder()
                .clientCredentials(clientCredentials -> clientCredentials.accessTokenResponseClient(tokenClient))
                .build());
        return manager;
    }

    @Bean
    RestClient inventoryRestClient(RestClient.Builder builder, InventoryProperties properties,
            OAuth2AuthorizedClientManager inventoryAuthorizedClientManager,
            OAuth2AuthorizedClientService authorizedClients) {
        builder.requestFactory(requestFactory(properties));
        return configure(builder, properties, inventoryAuthorizedClientManager, authorizedClients).build();
    }

    /**
     * Base URL and the token interceptor. Separate from the request factory so tests can bind the builder to a mock
     * server ({@code MockRestServiceServer}) and still exercise the real interceptor.
     */
    static RestClient.Builder configure(RestClient.Builder builder, InventoryProperties properties,
            OAuth2AuthorizedClientManager manager, OAuth2AuthorizedClientService authorizedClients) {
        OAuth2ClientHttpRequestInterceptor tokens = new OAuth2ClientHttpRequestInterceptor(manager);
        tokens.setClientRegistrationIdResolver(request -> properties.clientRegistrationId());
        tokens.setPrincipalResolver(request -> SERVICE_PRINCIPAL);
        tokens.setAuthorizationFailureHandler(OAuth2ClientHttpRequestInterceptor.authorizationFailureHandler(authorizedClients));
        return builder.baseUrl(properties.baseUrl()).requestInterceptor(tokens);
    }

    private static SimpleClientHttpRequestFactory requestFactory(InventoryProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.connectTimeout());
        factory.setReadTimeout(properties.readTimeout());
        return factory;
    }
}
