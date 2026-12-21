package io.github.debajdutta.orderservice.inventory;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import io.github.debajdutta.orderservice.common.exception.BusinessRuleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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
 * "in stock", 409 or 503, with its log line: identifiers only (quantities, status, error type), never the token or the
 * product.
 */
@ExtendWith(OutputCaptureExtension.class)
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
    void inStockWithOrderServicesOwnToken(CapturedOutput output) {
        inventory.expect(requestTo(containsString("/api/v1/stock?product=Wireless")))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("{\"product\":\"Wireless Mouse\",\"quantity\":120}", MediaType.APPLICATION_JSON));

        assertThatNoException().isThrownBy(() -> check.requireInStock("Wireless Mouse", 2));
        inventory.verify();
        // The token is the service's own: registration "inventory", principal "order-service" (never the user)
        assertThat(tokenRequest.get().getClientRegistrationId()).isEqualTo("inventory");
        assertThat(tokenRequest.get().getPrincipal().getName()).isEqualTo("order-service");
        assertThat(output).contains("Stock check: available (requested 2, in stock 120)").doesNotContain("test-token");
        assertThat(stockCheckLines(output)).noneMatch(line -> line.contains("Wireless Mouse"));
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
    void notEnoughStockIs409(CapturedOutput output) {
        inventory.expect(requestTo(containsString("/api/v1/stock")))
                .andRespond(withSuccess("{\"product\":\"Standing Desk\",\"quantity\":0}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> check.requireInStock("Standing Desk", 1))
                .isInstanceOf(BusinessRuleException.class).hasMessage(InventoryStockCheck.NOT_ENOUGH);
        assertThat(output).contains("Stock check: not enough (requested 1, in stock 0) -> 409");
        assertThat(stockCheckLines(output)).noneMatch(line -> line.contains("Standing Desk"));
    }

    @Test
    void unknownProductIs409(CapturedOutput output) {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> check.requireInStock("Time Machine", 1)).isInstanceOf(BusinessRuleException.class);
        assertThat(output).contains("Stock check: unknown product (requested 1) -> 409");
        assertThat(stockCheckLines(output)).noneMatch(line -> line.contains("Time Machine"));
    }

    @Test
    void inventoryFailingIs503(CapturedOutput output) {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> check.requireInStock("Desk Lamp", 1)).isInstanceOf(StockCheckUnavailableException.class);
        assertThat(output).contains("WARN").contains("Stock check failed: inventory-service answered 500 -> 503");
    }

    @Test
    void inventoryRefusingTheTokenIs503(CapturedOutput output) {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> check.requireInStock("Desk Lamp", 1)).isInstanceOf(StockCheckUnavailableException.class);
        // A configuration problem on our side: ERROR, so it's noticed
        assertThat(output).contains("ERROR")
                .contains("Stock check refused by inventory-service (403): check order-service's client and scopes -> 503")
                .doesNotContain("test-token");
    }

    @Test
    void timeoutIs503(CapturedOutput output) {
        inventory.expect(requestTo(containsString("/api/v1/stock"))).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out");
        });

        assertThatThrownBy(() -> check.requireInStock("Desk Lamp", 1)).isInstanceOf(StockCheckUnavailableException.class);
        // The root cause type, not Spring's wrapper (ResourceAccessException): it says what went wrong
        assertThat(output).contains("Stock check failed: inventory-service unreachable (SocketTimeoutException) -> 503");
    }

    @Test
    void noTokenIs503AndInventoryIsNotCalled(CapturedOutput output) {
        InventoryStockCheck withoutToken = newCheck(request -> {
            throw new ClientAuthorizationException(new OAuth2Error("invalid_client"), "inventory");
        });

        assertThatThrownBy(() -> withoutToken.requireInStock("Desk Lamp", 1))
                .isInstanceOf(StockCheckUnavailableException.class);
        inventory.verify();   // no request was expected, none was sent
        assertThat(output).contains("Stock check failed: no token for inventory-service (invalid_client) -> 503")
                .doesNotContain("test-secret");
    }

    /** Our log lines only (framework DEBUG output may show the encoded request URL). */
    private static List<String> stockCheckLines(CapturedOutput output) {
        return output.getOut().lines().filter(line -> line.contains("Stock check")).toList();
    }
}
