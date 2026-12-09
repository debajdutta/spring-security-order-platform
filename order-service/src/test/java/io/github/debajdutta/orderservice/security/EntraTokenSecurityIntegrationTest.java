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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The access policy with <b>Microsoft Entra ID</b> tokens (profile {@code entra}, the real
 * {@code application-entra.properties}): Entra's names ({@code scp: "Orders.Read Orders.Write"},
 * {@code roles: ["Orders.Writer"]}) must give exactly the same decisions as our auth-server's tokens
 * ({@link OrderSecurityIntegrationTest}), and the caller must be the token's {@code oid}, prefixed {@code entra:}.
 * <p>
 * The tokens are built here with the claims Entra issues (see the README section "What Entra's tokens contain") and returned by a mocked
 * {@link IssuerJwtDecoders}, so each request goes through the real issuer selection, converter (principal claim,
 * prefix, name mapping), the URL
 * rules, the role hierarchy and the ownership check. What the mock skips is signature, issuer and audience
 * checking, which Spring Security does with the tenant's keys; that part is tested by hand against Entra.
 *
 *   paige  Orders.Reader   read only
 *   penn   Orders.Writer   create, change own orders
 *   ada    Orders.Admin    change any order, delete
 *   noah   (no role)       nothing
 *   order-batch            application token (idtyp=app): roles, no scp; Orders.Reader also grants orders.read
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("entra")
@TestPropertySource(properties = {
        // Placeholders of application-entra.properties (start.sh loads the real ones from infra/entra/generated/entra.env)
        "ENTRA_ISSUER_URI=https://login.microsoftonline.com/00000000-0000-0000-0000-00000000000t/v2.0",
        "ENTRA_API_CLIENT_ID=00000000-0000-0000-0000-0000000000a1",
        // Own in-memory database, so this context doesn't drop the tables of the other test contexts
        "spring.datasource.url=jdbc:h2:mem:orders_entra_test;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@ExtendWith(OutputCaptureExtension.class)
class EntraTokenSecurityIntegrationTest {

    private static final String POSTMAN_APP = "00000000-0000-0000-0000-0000000000c1";
    private static final String BATCH_APP = "00000000-0000-0000-0000-0000000000c2";
    private static final String BATCH_SERVICE_PRINCIPAL = "00000000-0000-0000-0000-0000000000b2";
    private static final String PAIGE = "00000000-0000-0000-0000-00000000000a";
    private static final String PENN = "00000000-0000-0000-0000-00000000000b";
    private static final String ADA = "00000000-0000-0000-0000-00000000000c";
    private static final String NOAH = "00000000-0000-0000-0000-00000000000d";

    private static final String NEW_ORDER = """
            {"customerName":"Entra Test","product":"Keyboard","quantity":1,"unitPrice":10.00,"region":"EU"}
            """;
    private static final String CONFIRM = "{\"status\":\"CONFIRMED\"}";

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;
    @MockitoBean IssuerJwtDecoders decoders;

    private long pennsOrder;
    private long adasOrder;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        // Data-level access (phase 5): every order here is EU, so the Entra callers get an EU grant (ADMIN needs none)
        grants.deleteAll();
        for (String oid : List.of(PAIGE, PENN, BATCH_SERVICE_PRINCIPAL)) {
            grants.save(RegionGrant.of("entra:" + oid, Region.EU, "test"));
        }
        // Orders created with Entra tokens are recorded under "entra:" + the creator's oid
        pennsOrder = orders.save(Order.create("C1", "Mouse", 1, new BigDecimal("5.00"), Region.EU, "entra:" + PENN)).getId();
        adasOrder = orders.save(Order.create("C2", "Lamp", 1, new BigDecimal("20.00"), Region.EU, "entra:" + ADA)).getId();
    }

    // ---------- Users (Authorization Code + PKCE through Postman): scp + roles ----------

    @Test
    void readerCanReadButNotCreateAlthoughTheAppMayWrite(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(user("paige", PAIGE, "Orders.Reader"))).andExpect(status().isOk());
        // scp says Orders.Write (Postman may write), but paige's role is Reader: scope AND role -> 403
        mvc.perform(post("/api/v1/orders").with(user("paige", PAIGE, "Orders.Reader"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden());

        // The access log shows the oid and the effective (mapped) rights
        assertThat(output).contains("GET /api/v1/orders -> 200")
                .contains("issuer=entra user=entra:" + PAIGE + " client=" + POSTMAN_APP
                        + " roles=[READER] scopes=[orders.read, orders.write]");
    }

    @Test
    void writerCreatesAndIsRecordedByPrefixedOid() throws Exception {
        mvc.perform(post("/api/v1/orders").with(user("penn", PENN, "Orders.Writer"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value("entra:" + PENN));
    }

    @Test
    void writerChangesOwnOrderButNotSomeoneElses() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(user("penn", PENN, "Orders.Writer"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/orders/" + adasOrder + "/status").with(user("penn", PENN, "Orders.Writer"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminChangesAnyOrderAndDeletes() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(user("ada", ADA, "Orders.Admin"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedBy").value("entra:" + ADA));
        mvc.perform(delete("/api/v1/orders/" + pennsOrder).with(user("ada", ADA, "Orders.Admin")))
                .andExpect(status().isNoContent());
    }

    @Test
    void userWithoutRoleIsForbidden() throws Exception {
        mvc.perform(get("/api/v1/orders").with(user("noah", NOAH))).andExpect(status().isForbidden());
    }

    @Test
    void roleNamedLikeOursButNotMappedIsIgnored() throws Exception {
        // Allow-list: "ADMIN" is not an Entra role we map, so it grants nothing
        mvc.perform(get("/api/v1/orders").with(user("noah", NOAH, "ADMIN"))).andExpect(status().isForbidden());
    }

    // ---------- Application token (Client Credentials): roles, no scp ----------

    @Test
    void applicationTokenCanReadButNotWrite(CapturedOutput output) throws Exception {
        // The application permission Orders.Reader is the app's only grant: role READER and scope orders.read
        mvc.perform(get("/api/v1/orders").with(batchApp(true))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/orders").with(batchApp(true)).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden());

        assertThat(output).contains("GET /api/v1/orders -> 200")
                .contains("user=entra:" + BATCH_SERVICE_PRINCIPAL + " client=" + BATCH_APP + " roles=[READER] scopes=[orders.read]");
    }

    @Test
    void applicationTokenWithoutTheMarkerIsForbidden() throws Exception {
        // No idtyp=app (e.g. a token issued before the optional claim was configured): no scope -> 403, never a guess
        mvc.perform(get("/api/v1/orders").with(batchApp(false))).andExpect(status().isForbidden());
    }

    // ---------- Tokens shaped like Entra's ----------

    /** A user's token through Postman: pairwise sub, oid, delegated scopes in scp, app roles. */
    private RequestPostProcessor user(String name, String oid, String... roles) {
        Jwt.Builder token = entraToken(name)
                .subject("pairwise-" + name)              // differs per app: never used
                .claim("oid", oid)
                .claim("azp", POSTMAN_APP)
                .claim("azpacr", "0")
                .claim("scp", "Orders.Read Orders.Write")
                .claim("preferred_username", "ssop." + name + "@example.onmicrosoft.com");
        if (roles.length > 0) {
            token.claim(TokenAuthorities.ROLES_CLAIM, List.of(roles));
        }
        return bearer(token.build());
    }

    /** order-batch acting for itself: sub = oid = its service principal, application role, no scp; idtyp=app if marked. */
    private RequestPostProcessor batchApp(boolean marked) {
        Jwt.Builder token = entraToken(marked ? "batch" : "batch-unmarked")
                .subject(BATCH_SERVICE_PRINCIPAL)
                .claim("oid", BATCH_SERVICE_PRINCIPAL)
                .claim("azp", BATCH_APP)
                .claim("azpacr", "1")
                .claim(TokenAuthorities.ROLES_CLAIM, List.of("Orders.Reader"));
        if (marked) {
            token.claim("idtyp", "app");
        }
        return bearer(token.build());
    }

    private static final String ENTRA_ISSUER = "https://login.microsoftonline.com/00000000-0000-0000-0000-00000000000t/v2.0";

    /** The token string carries the Entra iss (the API picks the issuer from it); the claims come from the mock. */
    private static Jwt.Builder entraToken(String id) {
        return Jwt.withTokenValue(TestTokens.jwt(ENTRA_ISSUER, id))
                .header("alg", "RS256")
                .issuer(ENTRA_ISSUER)
                .audience(List.of("00000000-0000-0000-0000-0000000000a1"))
                .claim("ver", "2.0")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600));
    }

    /** Sends the token as "Authorization: Bearer ..."; the mocked decoder of issuer "entra" returns its claims. */
    private RequestPostProcessor bearer(Jwt token) {
        when(decoders.decode(TestTokens.issuerNamed("entra"), eq(token.getTokenValue()))).thenReturn(token);
        return request -> {
            request.addHeader("Authorization", "Bearer " + token.getTokenValue());
            return request;
        };
    }
}
