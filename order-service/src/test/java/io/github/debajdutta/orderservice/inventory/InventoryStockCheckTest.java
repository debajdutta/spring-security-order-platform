package io.github.debajdutta.orderservice.inventory;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import io.github.debajdutta.orderservice.common.exception.BusinessRuleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.ClientAuthorizationException;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * The real stock check against a mock inventory-service ({@link MockRestServiceServer}), with the real token
 * interceptor from {@link InventoryClientConfig#configure}. The token manager is a stub returning a fixed token, so no
 * auth-server is needed; what's checked is that the call carries order-service's token and that every answer maps to
 * "in stock", 409 or 503.
 */
class InventoryStockCheckTest {

    private static final ClientRegistration REGISTRATION = ClientRegistration.withRegistrationId("inventory")
            .clientId("order-service").clientSecret("test-secret")
            .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
            .tokenUri("http://localhost:9000/oauth2/token").scope("inventory.read")
            .build();
    private static final InventoryProperties PROPERTIES = new InventoryProperties("http://inventory.test", "inventory",
            Duration.ofSeconds(2), Duration.ofSeconds(3), "inventory-client");

    private final AtomicReference<OAuth2AuthorizeRequest> tokenRequest = new AtomicReference<>();
    private final OAuth2AuthorizedClientService authorizedClients =
            new InMemoryOAuth2AuthorizedClientService(new InMemoryClientRegistrationRepository(REGISTRATION));

    private MockRestServiceServer inventory;
    private InventoryStockCheck check;

    @BeforeEach
    void setUp() {
        OAuth2AuthorizedClientManager manager = request -> {
            tokenRequest.set(request);
            OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "test-token",
                    Instant.now(), Instant.now().plusSeconds(300));
            return new OAuth2AuthorizedClient(REGISTRATION, request.getPrincipal().getName(), token);
        };
        check = newCheck(manager);
    }

    private InventoryStockCheck newCheck(OAuth2AuthorizedClientManager manager) {
        RestClient.Builder builder = RestClient.builder();
        inventory = MockRestServiceServer.bindTo(builder).build();
        return new InventoryStockCheck(InventoryClientConfig.configure(builder, PROPERTIES, manager, authorizedClients).build());
    }

    @Test
    void inStockWithOrderServicesOwnToken() {
        inventory.expect(requestTo(containsString("/api/v1/stock?product=Wireless")))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("{\"product\":\"Wireless Mouse\",\"quantity\":120}", MediaType.APPLICATION_JSON));

        assertThatNoException().isThrownBy(() -> check.requireInStock("Wireless Mouse", 2));
        inventory.verify();
        // The token is the service's own: registration "inventory", principal "order-service" (never the user)
        assertThat(tokenRequest.get().getClientRegistrationId()).isEqualTo("inventory");
        assertThat(tokenRequest.get().getPrincipal().getName()).isEqualTo("order-service");
    }

    @Test
    void productNameIsEncoded() {
        // A real sample product: "%" and spaces must arrive as part of the value
        inventory.expect(requestTo(containsString("/api/v1/stock?product=Laptop%20Sleeve%2015%25")))
                .andRespond(withSuccess("{\"product\":\"Laptop Sleeve 15%\",\"quantity\":70}", MediaType.APPLICATION_JSON));

        assertThatNoException().isThrownBy(() -> check.requireInStock("Laptop Sleeve 15%", 1));
        inventory.verify();
    }

    @Test
    void notEnoughStockIs409() {
        inventory.expect(requestTo(containsString("/api/v1/stock")))
                .andRespond(withSuccess("{\"product\":\"Standing Desk\",\"quantity\":0}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> check.requireInStock("Standing Desk", 1))
                .isInstanceOf(BusinessRuleException.class).hasMessage(InventoryStockCheck.NOT_ENOUGH);
    }

    @Test
    void unknownProductIs409() {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> check.requireInStock("Time Machine", 1)).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void inventoryFailingIs503() {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> check.requireInStock("Desk Lamp", 1)).isInstanceOf(StockCheckUnavailableException.class);
    }

    @Test
    void inventoryRefusingTheTokenIs503() {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> check.requireInStock("Desk Lamp", 1)).isInstanceOf(StockCheckUnavailableException.class);
    }

    @Test
    void timeoutIs503() {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out");
        });

        assertThatThrownBy(() -> check.requireInStock("Desk Lamp", 1)).isInstanceOf(StockCheckUnavailableException.class);
    }

    @Test
    void noTokenIs503AndInventoryIsNotCalled() {
        InventoryStockCheck withoutToken = newCheck(request -> {
            throw new ClientAuthorizationException(new OAuth2Error("invalid_client"), "inventory");
        });

        assertThatThrownBy(() -> withoutToken.requireInStock("Desk Lamp", 1))
                .isInstanceOf(StockCheckUnavailableException.class);
        inventory.verify();   // no request was expected, none was sent
    }
}
