package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The startup check of the configured token issuers: a misconfiguration stops the app with a clear message. */
class TrustedIssuersPropertiesTest {

    private static final TrustedIssuersProperties.Issuer AUTH_SERVER = new TrustedIssuersProperties.Issuer(
            "http://localhost:9000", "order-service", null, null, null, null, null);
    private static final TrustedIssuersProperties.Issuer ENTRA = new TrustedIssuersProperties.Issuer(
            "https://login.microsoftonline.com/tenant/v2.0", "api-client-id", "oid", "entra:", null, null, null);

    @Test
    void everyConfiguredIssuerIsTrustedWithItsDefaults() {
        var properties = new TrustedIssuersProperties(Map.of("entra", ENTRA, "auth-server", AUTH_SERVER));

        assertThat(properties.trusted()).extracting(TrustedIssuersProperties.Named::name)
                .containsExactly("auth-server", "entra");   // sorted by name
        assertThat(properties.trusted().get(0).settings()).satisfies(issuer -> {
            assertThat(issuer.principalClaim()).isEqualTo("sub");
            assertThat(issuer.idPrefix()).isEmpty();
            assertThat(issuer.appToken().enabled()).isFalse();
        });
    }

    @Test
    void noIssuerStopsStartup() {
        // e.g. SPRING_PROFILES_ACTIVE=debug alone: the default profile auth-server doesn't apply
        assertThatThrownBy(new TrustedIssuersProperties(Map.of())::trusted)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No token issuer configured").hasMessageContaining("auth-server,debug");
    }

    @Test
    void issuerWithoutUriStopsStartup() {
        var broken = new TrustedIssuersProperties.Issuer(null, "order-service", null, null, null, null, null);

        assertThatThrownBy(new TrustedIssuersProperties(Map.of("partner", broken))::trusted)
                .hasMessageContaining("'partner' has no issuer-uri");
    }

    @Test
    void twoIssuersWithTheSameIssuerUriStopStartup() {
        var properties = new TrustedIssuersProperties(Map.of("a", AUTH_SERVER, "b", AUTH_SERVER));

        assertThatThrownBy(properties::trusted).hasMessageContaining("same issuer-uri");
    }
}
