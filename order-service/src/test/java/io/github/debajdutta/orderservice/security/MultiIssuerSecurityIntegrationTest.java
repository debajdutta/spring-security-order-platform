package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * One order-service trusting <b>two token issuers</b> (profiles {@code auth-server,entra}): our auth-server and Microsoft
 * Entra ID, each with its own users, keys, audience and claim names.
 * <ul>
 *   <li>the issuer is chosen from the token's {@code iss}; only configured issuers are used, any other gets 401 without
 *       its keys ever being requested;</li>
 *   <li>each token is read with its own issuer's settings: our names as they are for the auth-server, Entra's names
 *       mapped for Entra; one issuer's names mean nothing to the other;</li>
 *   <li>IDs are namespaced per issuer ({@code penn} vs {@code entra:<oid>}): an ID is only unique within its issuer,
 *       so a user of one issuer can never own another issuer's user's orders, even with the same raw ID;</li>
 *   <li>the access rules are the same for everyone.</li>
 * </ul>
 * Signature checking is replaced by a mocked {@link IssuerJwtDecoders} (per issuer), as in the other security tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"auth-server", "entra"})
@TestPropertySource(properties = {
        "ENTRA_ISSUER_URI=" + MultiIssuerSecurityIntegrationTest.ENTRA,
        "ENTRA_API_CLIENT_ID=00000000-0000-0000-0000-0000000000a1",
        // Own in-memory database, so this context doesn't drop the tables of the other test contexts
        "spring.datasource.url=jdbc:h2:mem:orders_multi_issuer_test;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@ExtendWith(OutputCaptureExtension.class)
class MultiIssuerSecurityIntegrationTest {

    static final String AUTH_SERVER = "http://localhost:9000";
    static final String ENTRA = "https://login.microsoftonline.com/00000000-0000-0000-0000-00000000000t/v2.0";
    private static final String PAIGE_OID = "00000000-0000-0000-0000-00000000000a";

    private static final String NEW_ORDER = """
            {"customerName":"Multi Test","product":"Keyboard","quantity":1,"unitPrice":10.00,"region":"EU"}
            """;
    private static final String CONFIRM = "{\"status\":\"CONFIRMED\"}";

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;
    @MockitoBean IssuerJwtDecoders decoders;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        // Data-level access (phase 5): every order here is EU; grants for the callers of both issuers
        grants.deleteAll();
        for (String principal : List.of("paige", "penn", "order-batch", "entra:penn", "entra:" + PAIGE_OID,
                "entra:00000000-0000-0000-0000-0000000000b2")) {
            grants.save(RegionGrant.of(principal, Region.EU, "test"));
        }
    }

    // ---------- Both issuers, one service ----------

    @Test
    void tokensFromBothIssuersAreAccepted(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(authServerUser("paige", "READER"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders").with(entraUser("paige", PAIGE_OID, "Orders.Reader"))).andExpect(status().isOk());

        // The access log says which issuer each call came from
        assertThat(output).contains("issuer=auth-server user=paige client=postman roles=[READER]")
                .contains("issuer=entra user=entra:" + PAIGE_OID);
    }

    @Test
    void eachIssuerIsReadWithItsOwnNames() throws Exception {
        // Entra's role name means nothing coming from the auth-server (no mapping there: ROLE_Orders.Reader matches no rule)
        mvc.perform(get("/api/v1/orders").with(authServerUser("paige", "Orders.Reader"))).andExpect(status().isForbidden());
        // ...and our role name means nothing coming from Entra (allow-list: READER is not an Entra role we map)
        mvc.perform(get("/api/v1/orders").with(entraUser("paige", PAIGE_OID, "READER"))).andExpect(status().isForbidden());
    }

    @Test
    void applicationTokensOfBothIssuersCanRead() throws Exception {
        mvc.perform(get("/api/v1/orders").with(authServerBatch())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders").with(entraBatch())).andExpect(status().isOk());
    }

    // ---------- Identity: an ID is only unique within its issuer ----------

    @Test
    void sameRawIdFromAnotherIssuerIsAnotherUser() throws Exception {
        // penn of the auth-server owns this order
        long pennsOrder = orders.save(Order.create("C1", "Mouse", 1, new BigDecimal("5.00"), Region.EU, "penn")).getId();

        // An Entra user whose ID happens to be "penn" is a different person: "entra:penn", not "penn"
        RequestPostProcessor otherPenn = entraUser("other-penn", "penn", "Orders.Writer");
        mvc.perform(post("/api/v1/orders").with(otherPenn).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value("entra:penn"));
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(otherPenn)
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isForbidden());

        // The real penn still can
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(authServerUser("penn", "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk());
    }

    // ---------- Untrusted or forged ----------

    @Test
    void unknownIssuerIs401AndNeverContacted(CapturedOutput output) throws Exception {
        String token = TestTokens.jwt("https://unknown-issuer.example", "x");

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("invalid_token")));

        verify(decoders, never()).decode(any(), anyString());   // no key lookup for an issuer we don't trust
        assertThat(output).contains("reason=\"Invalid issuer\"")
                .contains("token(unverified): iss=https://unknown-issuer.example");
    }

    @Test
    void tokenIsVerifiedWithTheKeysOfTheIssuerItNames() throws Exception {
        // A token claiming to come from the auth-server is checked with the auth-server's keys; signed by anyone
        // else (e.g. an Entra token with a rewritten iss) the signature fails -> 401
        String token = TestTokens.jwt(AUTH_SERVER, "forged");
        when(decoders.decode(TestTokens.issuerNamed("auth-server"), eq(token)))
                .thenThrow(new BadJwtException("Signed JWT rejected: Another algorithm expected, or no matching key(s) found"));

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        verify(decoders, never()).decode(TestTokens.issuerNamed("entra"), anyString());
    }

    // ---------- Tokens as each issuer signs them ----------

    /** Our auth-server's user token: sub, client_id, scope list, roles in our names. */
    private RequestPostProcessor authServerUser(String user, String... roles) {
        return bearer("auth-server", token(AUTH_SERVER, user)
                .subject(user)
                .claim("client_id", "postman")
                .claim("scope", List.of("openid", "orders.read", "orders.write"))
                .claim(TokenAuthorities.ROLES_CLAIM, List.of(roles))
                .build());
    }

    /** Our auth-server's application token (Client Credentials): its scope and application role. */
    private RequestPostProcessor authServerBatch() {
        return bearer("auth-server", token(AUTH_SERVER, "order-batch")
                .subject("order-batch")
                .claim("client_id", "order-batch")
                .claim("scope", List.of("orders.read"))
                .claim(TokenAuthorities.ROLES_CLAIM, List.of("READER"))
                .build());
    }

    /** Entra's user token: pairwise sub, oid, scp string, Entra role names. */
    private RequestPostProcessor entraUser(String name, String oid, String... roles) {
        return bearer("entra", token(ENTRA, "entra-" + name)
                .subject("pairwise-" + name)
                .claim("oid", oid)
                .claim("azp", "00000000-0000-0000-0000-0000000000c1")
                .claim("scp", "Orders.Read Orders.Write")
                .claim(TokenAuthorities.ROLES_CLAIM, List.of(roles))
                .build());
    }

    /** Entra's application token: idtyp=app, application permission, no scp. */
    private RequestPostProcessor entraBatch() {
        return bearer("entra", token(ENTRA, "entra-batch")
                .subject("00000000-0000-0000-0000-0000000000b2")
                .claim("oid", "00000000-0000-0000-0000-0000000000b2")
                .claim("azp", "00000000-0000-0000-0000-0000000000c2")
                .claim("idtyp", "app")
                .claim(TokenAuthorities.ROLES_CLAIM, List.of("Orders.Reader"))
                .build());
    }

    private static Jwt.Builder token(String issuer, String id) {
        return Jwt.withTokenValue(TestTokens.jwt(issuer, id))
                .header("alg", "RS256")
                .issuer(issuer)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600));
    }

    /** Sends the token; the mocked decoder of that issuer (and only that one) returns its claims. */
    private RequestPostProcessor bearer(String issuerName, Jwt token) {
        when(decoders.decode(TestTokens.issuerNamed(issuerName), eq(token.getTokenValue())))
                .thenReturn(token);
        return request -> {
            request.addHeader("Authorization", "Bearer " + token.getTokenValue());
            return request;
        };
    }
}
