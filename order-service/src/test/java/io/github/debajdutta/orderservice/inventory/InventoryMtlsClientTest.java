package io.github.debajdutta.orderservice.inventory;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import javax.net.ssl.SSLParameters;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import io.github.debajdutta.orderservice.support.TestPki;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslStoreBundle;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * order-service's inventory client over real HTTPS with mutual TLS: a small JDK HTTPS server stands in for
 * inventory-service and <b>requires</b> a client certificate from the test CA. Checks our wiring
 * ({@link InventoryClientConfig#requestFactory}): the client presents order-service's certificate, trusts only the
 * platform CA, and a TLS failure ends as 503 (fail closed). Certificates from {@link TestPki}; the token manager is a
 * stub (no auth-server). The TLS failure's log line says which side refused.
 */
@ExtendWith(OutputCaptureExtension.class)
class InventoryMtlsClientTest {

    private static final TestPki PKI = TestPki.get();

    private static final ClientRegistration REGISTRATION = ClientRegistration.withRegistrationId("inventory")
            .clientId("order-service").clientSecret("test-secret")
            .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
            .tokenUri("http://localhost:9000/oauth2/token").scope("inventory.read")
            .build();

    /** The client certificate's subject as the server saw it. */
    private final AtomicReference<String> callerSeenByServer = new AtomicReference<>();

    private HttpsServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void presentsOrderServicesCertificateAndGetsTheStock() throws Exception {
        start(PKI.inventoryService());

        assertThatNoException().isThrownBy(() -> client(PKI.orderService()).requireInStock("Wireless Mouse", 2));
        assertThat(callerSeenByServer.get()).isEqualTo("CN=order-service");
    }

    @Test
    void serverWithACertificateFromAnotherCaIsNotTrusted(CapturedOutput output) throws Exception {
        // Someone else answering on inventory's address: order-service trusts only the platform CA
        start(PKI.foreignServer());

        assertThatThrownBy(() -> client(PKI.orderService()).requireInStock("Wireless Mouse", 2))
                .isInstanceOf(StockCheckUnavailableException.class);
        assertThat(callerSeenByServer.get()).isNull();
        // "PKIX path building failed": we don't trust the server's certificate (not "the server refused ours")
        assertThat(output).contains("Stock check failed: TLS handshake with inventory-service failed (SSLHandshakeException:")
                .contains("PKIX");
    }

    @Test
    void withoutAClientCertificateTheServerRefusesTheConnection() throws Exception {
        start(PKI.inventoryService());

        assertThatThrownBy(() -> client(null).requireInStock("Wireless Mouse", 2))
                .isInstanceOf(StockCheckUnavailableException.class);
        assertThat(callerSeenByServer.get()).isNull();
    }

    /** An HTTPS server on localhost with {@code certificate}, requiring a client certificate from the test CA. */
    private void start(TestPki.Issued certificate) throws Exception {
        server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(PKI.serverContext(certificate, PKI.ca().certificate())) {
            @Override
            public void configure(HttpsParameters params) {
                SSLParameters ssl = getSSLContext().getDefaultSSLParameters();
                ssl.setNeedClientAuth(true);
                params.setSSLParameters(ssl);
            }
        });
        server.createContext("/api/v1/stock", exchange -> {
            Certificate[] peer = ((HttpsExchange) exchange).getSSLSession().getPeerCertificates();
            callerSeenByServer.set(((X509Certificate) peer[0]).getSubjectX500Principal().getName());
            byte[] body = "{\"product\":\"Wireless Mouse\",\"quantity\":120}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    /**
     * The real stock check with the real request factory and token interceptor, as the application builds them,
     * presenting {@code clientCertificate} (none if null) and trusting only the test CA.
     */
    private InventoryStockCheck client(TestPki.Issued clientCertificate) {
        InventoryProperties properties = new InventoryProperties("https://localhost:" + server.getAddress().getPort(),
                "inventory", Duration.ofSeconds(2), Duration.ofSeconds(3), "inventory-client");
        SslBundle tls = SslBundle.of(SslStoreBundle.of(PKI.keyStore(clientCertificate), "test",
                PKI.trustStore(PKI.ca().certificate())));
        OAuth2AuthorizedClientManager tokens = request -> new OAuth2AuthorizedClient(REGISTRATION,
                request.getPrincipal().getName(), new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                        "test-token", Instant.now(), Instant.now().plusSeconds(300)));
        RestClient.Builder builder = RestClient.builder()
                .requestFactory(InventoryClientConfig.requestFactory(properties, tls));
        return new InventoryStockCheck(InventoryClientConfig.configure(builder, properties, tokens,
                new InMemoryOAuth2AuthorizedClientService(new InMemoryClientRegistrationRepository(REGISTRATION)))
                .build());
    }
}
