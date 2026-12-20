package io.github.debajdutta.orderservice.inventory;

import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.util.Collections;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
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
 *   <li><b>Mutual TLS to inventory-service</b> (phase 7.2): the stock call runs over HTTPS with the SSL bundle
 *       {@code inventory-client} ({@link InventoryProperties#sslBundle()}): order-service presents its client
 *       certificate ({@code CN=order-service}) and trusts only the platform CA for this connection. So inventory-service
 *       knows which workload is calling before it reads the token, and the traffic is encrypted. The token request to
 *       the auth-server doesn't use this bundle.</li>
 *   <li><b>No startup dependency:</b> the token endpoint is configured directly
 *       ({@code spring.security.oauth2.client.provider.auth-server.token-uri}), not discovered, so order-service starts
 *       even when the auth-server is down.</li>
 * </ul>
 * The client secret comes from {@code ORDER_SERVICE_CLIENT_SECRET} ({@code .env.local}); it is never logged.
 */
@Configuration
@EnableConfigurationProperties(InventoryProperties.class)
class InventoryClientConfig {

    private static final Logger log = LoggerFactory.getLogger(InventoryClientConfig.class);

    /** Whom the service's token is stored under: the service itself, never a user. */
    static final Authentication SERVICE_PRINCIPAL = UsernamePasswordAuthenticationToken.unauthenticated("order-service", null);

    @Bean
    OAuth2AuthorizedClientManager inventoryAuthorizedClientManager(ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService authorizedClients, InventoryProperties properties) {
        RestClientClientCredentialsTokenResponseClient tokenClient = new RestClientClientCredentialsTokenResponseClient();
        // Same converters and error handler as Spring's default token client, plus our timeouts
        tokenClient.setRestClient(RestClient.builder()
                .requestFactory(requestFactory(properties, null))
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
            OAuth2AuthorizedClientService authorizedClients, SslBundles sslBundles) {
        SslBundle tls = sslBundles.getBundle(properties.sslBundle());
        log.info("Inventory client: {}, client certificate {}, trusting the platform CA only", properties.baseUrl(),
                describe(tls));
        builder.requestFactory(requestFactory(properties, tls));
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

    /**
     * Timeouts, and for the stock call the SSL bundle (client certificate + trusted CA); {@code tls} is null for the
     * token request. Spring Boot's builder creates one JDK {@code HttpClient} with the bundle's SSL context, so
     * connections (and TLS sessions) are reused between calls; host names are verified as usual (inventory-service's
     * certificate names localhost and inventory-service).
     */
    static ClientHttpRequestFactory requestFactory(InventoryProperties properties, SslBundle tls) {
        return ClientHttpRequestFactoryBuilder.jdk().build(HttpClientSettings.defaults()
                .withTimeouts(properties.connectTimeout(), properties.readTimeout())
                .withSslBundle(tls));
    }

    /** For the startup log: the client certificate's subject and expiry, never the key. */
    private static String describe(SslBundle tls) {
        try {
            KeyStore keys = tls.getStores().getKeyStore();
            if (keys != null) {
                for (String alias : Collections.list(keys.aliases())) {
                    if (keys.getCertificate(alias) instanceof X509Certificate cert) {
                        return cert.getSubjectX500Principal().getName() + " (expires " + cert.getNotAfter().toInstant() + ")";
                    }
                }
            }
        } catch (KeyStoreException ex) {
            // fall through
        }
        return "NONE (inventory-service will refuse the connection)";
    }
}
