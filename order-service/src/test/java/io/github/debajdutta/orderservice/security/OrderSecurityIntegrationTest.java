package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The access policy end to end with access tokens: each request carries a JWT built by
 * spring-security-test's {@code jwt()} with a subject and a {@code roles} claim, like the tokens
 * our auth-server issues, and goes through the real security filter chain, the real
 * {@link TokenAuthorities} converter, the URL rules (scope AND role), the role hierarchy and the method security.
 * Only signature checking is skipped ({@code jwt()} hands Spring an already-verified token);
 * the invalid-token test covers that path with an {@link IssuerJwtDecoders} that rejects the token.
 *
 *   paige  READER   read and search
 *   penn   WRITER   + create, and change only the orders he created
 *   ada    ADMIN    + change any order, delete, actuator
 *   noah   (none)   nothing (403)
 *   order-batch     a client acting for itself (Client Credentials), application role READER
 *
 * Also the safety net for the {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize} SpEL expressions in OrderService,
 * which the compiler cannot check.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderSecurityIntegrationTest {

    private static final String NEW_ORDER = """
            {"customerName":"Sec Test","product":"Keyboard","quantity":1,"unitPrice":10.00,"region":"EU"}
            """;
    /** PUT body: like the create body, without region (a region can't be changed). */
    private static final String REPLACE_ORDER = """
            {"customerName":"Sec Test","product":"Keyboard","quantity":1,"unitPrice":10.00}
            """;
    private static final String CONFIRM = "{\"status\":\"CONFIRMED\"}";

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;

    /** Replaces the decoders that would fetch the issuer's keys; only the invalid-token test uses it. */
    @MockitoBean IssuerJwtDecoders decoders;

    private long pennsOrder;
    private long adasOrder;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        // Data-level access (phase 5): every order here is EU, so the callers get an EU grant (ADMIN needs none)
        grants.deleteAll();
        for (String principal : List.of("paige", "penn", "order-batch")) {
            grants.save(RegionGrant.of(principal, Region.EU, "test"));
        }
        pennsOrder = orders.save(Order.create("C1", "Mouse", 1, new BigDecimal("5.00"), Region.EU, "penn")).getId();
        adasOrder = orders.save(Order.create("C2", "Lamp", 1, new BigDecimal("20.00"), Region.EU, "ada")).getId();
    }

    /** Scopes granted to a full client app (like Postman with read and write). */
    private static final String FULL_APP = "openid orders.read orders.write";
    /** Scopes granted to a read-only client app (e.g. a dashboard). */
    private static final String READ_ONLY_APP = "openid orders.read";

    /** A request with an access token for this user, these roles and a full app's scopes. */
    private static RequestPostProcessor as(String subject, String... roles) {
        return token(subject, FULL_APP, roles);
    }

    /** A request with an access token: subject, granted scopes (space-separated) and roles, as our auth-server issues them. */
    private static RequestPostProcessor token(String subject, String scopes, String... roles) {
        return jwt()
                .jwt(token -> {
                    token.subject(subject).claim("scope", scopes);
                    if (roles.length > 0) {
                        token.claim(TokenAuthorities.ROLES_CLAIM, List.of(roles));
                    }
                })
                .authorities(new TokenAuthorities());
    }

    private static RequestPostProcessor paige() { return as("paige", Roles.READER); }
    private static RequestPostProcessor penn()  { return as("penn", Roles.WRITER); }
    private static RequestPostProcessor ada()   { return as("ada", Roles.ADMIN); }
    private static RequestPostProcessor noah()  { return as("noah"); }

    // ---------- 401: no or invalid token ----------

    @Test
    void noTokenGets401WithBearerChallengeAndProblemDetails() throws Exception {
        mvc.perform(get("/api/v1/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("Bearer")))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    void invalidTokenGets401WithInvalidTokenError() throws Exception {
        // What the decoder reports for a bad signature, an expired token or a wrong issuer
        when(decoders.decode(any(), anyString())).thenThrow(new BadJwtException("Signed JWT rejected"));

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + TestTokens.jwt("http://localhost:9000", "t1")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("invalid_token")))
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    // ---------- URL rules (coarse gate) ----------

    @Test
    void readerCanReadAndSearchButNotWrite() throws Exception {
        mvc.perform(get("/api/v1/orders").with(paige())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders/search?state=open").with(paige())).andExpect(status().isOk());
        // paige's token may carry the orders.write scope (the app may write), but her role decides
        mvc.perform(post("/api/v1/orders").with(paige()).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    void writerCanReadThanksToRoleHierarchy() throws Exception {
        mvc.perform(get("/api/v1/orders").with(penn())).andExpect(status().isOk());
    }

    @Test
    void writerCreatesAndIsRecordedAsCreator() throws Exception {
        mvc.perform(post("/api/v1/orders").with(penn()).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value("penn"))     // the token's subject
                .andExpect(jsonPath("$.updatedBy").value("penn"));
    }

    @Test
    void writerCannotDelete() throws Exception {
        mvc.perform(delete("/api/v1/orders/" + pennsOrder).with(penn())).andExpect(status().isForbidden());
    }

    @Test
    void userWithoutRoleIsForbidden() throws Exception {
        mvc.perform(get("/api/v1/orders").with(noah())).andExpect(status().isForbidden());
    }

    @Test
    void actuatorDetailsAreAdminOnly() throws Exception {
        mvc.perform(get("/actuator/info").with(paige())).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/info").with(ada())).andExpect(status().isOk());
    }

    @Test
    void unlistedPathsAreDenied() throws Exception {
        mvc.perform(get("/api/v1/not-an-endpoint").with(ada())).andExpect(status().isForbidden());
    }

    // ---------- Scope AND role: the app's grant limits even a powerful user ----------

    @Test
    void writerThroughReadOnlyAppCanReadButNotWrite() throws Exception {
        RequestPostProcessor pennViaDashboard = token("penn", READ_ONLY_APP, Roles.WRITER);

        mvc.perform(get("/api/v1/orders").with(pennViaDashboard)).andExpect(status().isOk());
        // penn may write, but this app was only granted orders.read
        mvc.perform(post("/api/v1/orders").with(pennViaDashboard).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(pennViaDashboard)
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminThroughReadOnlyAppCannotDelete() throws Exception {
        mvc.perform(delete("/api/v1/orders/" + pennsOrder).with(token("ada", READ_ONLY_APP, Roles.ADMIN)))
                .andExpect(status().isForbidden());
    }

    @Test
    void roleWithoutAnyOrdersScopeIsForbidden() throws Exception {
        mvc.perform(get("/api/v1/orders").with(token("ada", "openid", Roles.ADMIN))).andExpect(status().isForbidden());
    }

    @Test
    void roleHierarchyStillAppliesWithScopes() throws Exception {
        // ADMIN passes WRITER rules (create) and READER rules (read) when the app has the scopes
        mvc.perform(get("/api/v1/orders").with(ada())).andExpect(status().isOk());
        mvc.perform(post("/api/v1/orders").with(ada()).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isCreated());
    }

    @Test
    void actuatorNeedsOnlyTheAdminRole() throws Exception {
        // Operations endpoint, not part of the orders API: no orders scope required
        mvc.perform(get("/actuator/info").with(token("ada", "openid", Roles.ADMIN))).andExpect(status().isOk());
    }

    // ---------- Machine clients (Client Credentials): application roles, no user ----------

    @Test
    void batchJobWithApplicationRoleCanReadButNotWrite() throws Exception {
        // Token for the order-batch client itself: sub = client id, its scope, its application role
        RequestPostProcessor orderBatch = token("order-batch", "orders.read", Roles.READER);

        mvc.perform(get("/api/v1/orders").with(orderBatch)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/orders").with(orderBatch).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden());
    }

    @Test
    void clientWithoutApplicationRoleIsForbidden() throws Exception {
        // A scope alone is not enough: no administrator assigned this client a role
        mvc.perform(get("/api/v1/orders").with(token("some-client", "orders.read"))).andExpect(status().isForbidden());
    }

    // ---------- Method security: ownership rule (@PreAuthorize in OrderService) ----------

    @Test
    void writerCanChangeStatusOfOwnOrder() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(penn())
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedBy").value("penn"));
    }

    @Test
    void writerCannotChangeSomeoneElsesOrder() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + adasOrder + "/status").with(penn())
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
        mvc.perform(put("/api/v1/orders/" + adasOrder).with(penn())
                        .contentType(MediaType.APPLICATION_JSON).content(REPLACE_ORDER))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanChangeAnyOrderAndDelete() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(ada())
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdBy").value("penn"))
                .andExpect(jsonPath("$.updatedBy").value("ada"));
        mvc.perform(delete("/api/v1/orders/" + pennsOrder).with(ada())).andExpect(status().isNoContent());
    }

    @Test
    void missingOrderIs404NotForbidden() throws Exception {
        mvc.perform(patch("/api/v1/orders/999999/status").with(penn())
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isNotFound());
    }
}
