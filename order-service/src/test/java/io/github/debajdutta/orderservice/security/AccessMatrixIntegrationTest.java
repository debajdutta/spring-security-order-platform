package io.github.debajdutta.orderservice.security;

import com.jayway.jsonpath.JsonPath;
import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * The access matrix: <b>who can do what, on which data</b>, in one place. Each row is one request and its expected
 * outcome, with a short reason. It proves the three layers of access control together:
 * <ol>
 *   <li><b>endpoint</b>: scope + role, checked in the security filter chain (403);</li>
 *   <li><b>records</b> (OWASP API1, BOLA): region grants and ownership, checked with method security; an order outside
 *       your regions answers 404, as if it didn't exist;</li>
 *   <li><b>fields</b> (OWASP API3, BOPLA): a READER sees the customer's name masked.</li>
 * </ol>
 * <p>
 * Callers (grants as seeded in {@link #setUp()}):
 * <pre>
 * paige        READER                       US
 * penn         WRITER                       EU
 * entra:&lt;oid&gt;  WRITER (Entra user)          EU
 * ada          ADMIN                        all regions (no grants needed)
 * noah         no role                      none
 * order-batch  READER application, read scope only   EU, US, APAC
 * </pre>
 * Orders: penn's EU order, ada's EU order, the Entra user's EU order, a US order.
 * <p>
 * The Entra user is given here by the name order-service gives it after reading an Entra token ({@code entra:<oid>});
 * reading the Entra token itself is tested in {@link MultiIssuerSecurityIntegrationTest}. The point of the row: the data
 * rules depend on the caller's name, roles and grants, never on which issuer signed the token.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccessMatrixIntegrationTest {

    private static final String ENTRA_USER = "entra:00000000-0000-0000-0000-0000000000e1";
    private static final String CUSTOMER = "Jane Doe";
    private static final String MASKED = "J*** D***";
    private static final String CONFIRM = "{\"status\":\"CONFIRMED\"}";
    private static final String REPLACE = "{\"customerName\":\"X\",\"product\":\"Y\",\"quantity\":1,\"unitPrice\":1.00}";
    private static final String GRANTS = "{\"regions\":[\"EU\"]}";

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;

    /** Order key (as used in the rows) to its id in this run. */
    private final Map<String, Long> ids = new HashMap<>();

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        grants.deleteAll();
        ids.put("penn's EU", save("penn", Region.EU));
        ids.put("ada's EU", save("ada", Region.EU));
        ids.put("entra's EU", save(ENTRA_USER, Region.EU));
        ids.put("US", save("seed", Region.US));
        grant("paige", Region.US);
        grant("penn", Region.EU);
        grant(ENTRA_USER, Region.EU);
        grant("order-batch", Region.EU, Region.US, Region.APAC);
    }

    // =====================================================================================================
    // 1. What you see: lists and search, filtered to your regions, the name masked for readers
    // =====================================================================================================

    static Stream<Arguments> views() {
        return Stream.of(
                //   caller          endpoint   status  regions seen           name masked  why
                view("paige",        "list",    200,    Set.of("US"),          true,        "READER: own region only, name masked"),
                view("paige",        "search",  200,    Set.of("US"),          true,        "search follows the same rules"),
                view("penn",         "list",    200,    Set.of("EU"),          false,       "WRITER: own region, full name"),
                view("penn",         "search",  200,    Set.of("EU"),          false,       "search follows the same rules"),
                view(ENTRA_USER,     "list",    200,    Set.of("EU"),          false,       "Entra WRITER: same rules as penn"),
                view(ENTRA_USER,     "search",  200,    Set.of("EU"),          false,       "same rules, other issuer"),
                view("ada",          "list",    200,    Set.of("EU", "US"),    false,       "ADMIN: every region"),
                view("ada",          "search",  200,    Set.of("EU", "US"),    false,       "ADMIN: every region"),
                view("order-batch",  "list",    200,    Set.of("EU", "US"),    true,        "application READER: granted all regions, name masked"),
                view("order-batch",  "search",  200,    Set.of("EU", "US"),    true,        "application READER: name masked"),
                view("noah",         "list",    403,    Set.of(),              false,       "no role: stopped at the endpoint"),
                view("noah",         "search",  403,    Set.of(),              false,       "no role: stopped at the endpoint"));
    }

    @ParameterizedTest(name = "{0} {1} -> {2} {3} masked={4} ({5})")
    @MethodSource("views")
    void whatYouSee(String caller, String endpoint, int status, Set<String> regions, boolean masked, String why)
            throws Exception {
        boolean list = endpoint.equals("list");
        MvcResult result = mvc.perform(get(list ? "/api/v1/orders" : "/api/v1/orders/search").with(as(caller)))
                .andReturn();

        assertThat(result.getResponse().getStatus()).as(why).isEqualTo(status);
        if (status != 200) {
            return;
        }
        String body = result.getResponse().getContentAsString();
        String items = list ? "$.content[*]" : "$.results[*]";
        List<String> seenRegions = JsonPath.read(body, items + ".region");
        List<String> names = JsonPath.read(body, items + (list ? ".customerName" : ".customer"));

        assertThat(new TreeSet<>(seenRegions)).as(why).isEqualTo(new TreeSet<>(regions));
        assertThat(names).as(why).isNotEmpty().containsOnly(masked ? MASKED : CUSTOMER);
    }

    // =====================================================================================================
    // 2. What you may do: one order, one action
    // =====================================================================================================

    static Stream<Arguments> actions() {
        return Stream.of(
                //   caller          action          target          status  why
                // --- read one order: outside your regions it doesn't exist ---
                act("paige",         "get",          "US",           200,    "READER, own region"),
                act("paige",         "get",          "penn's EU",    404,    "outside her regions: as if missing"),
                act("penn",          "get",          "ada's EU",     200,    "own region, anyone's order"),
                act("penn",          "get",          "US",           404,    "outside his regions"),
                act(ENTRA_USER,      "get",          "penn's EU",    200,    "Entra user, own region"),
                act(ENTRA_USER,      "get",          "US",           404,    "Entra user, outside region"),
                act("ada",           "get",          "US",           200,    "ADMIN: every region"),
                act("order-batch",   "get",          "US",           200,    "application, granted all regions"),
                act("noah",          "get",          "US",           403,    "no role: stopped at the endpoint"),
                act("noah",          "get",          "missing",      403,    "endpoint first: no hint whether it exists"),
                act("penn",          "get",          "missing",      404,    "unknown id: same answer as out of region"),
                // --- create: only in a region you hold ---
                act("penn",          "create",       "EU",           201,    "WRITER, own region"),
                act("penn",          "create",       "US",           403,    "WRITER, region not held"),
                act(ENTRA_USER,      "create",       "EU",           201,    "Entra WRITER, own region"),
                act(ENTRA_USER,      "create",       "US",           403,    "Entra WRITER, region not held"),
                act("ada",           "create",       "APAC",         201,    "ADMIN: any region"),
                act("paige",         "create",       "US",           403,    "READER: no write role"),
                act("order-batch",   "create",       "US",           403,    "application: read scope and role only"),
                // --- change status / replace: in your regions, and your own order (or ADMIN) ---
                act("penn",          "status",       "penn's EU",    200,    "own order, own region"),
                act("penn",          "status",       "ada's EU",     403,    "own region, someone else's order"),
                act("penn",          "status",       "US",           404,    "outside his regions: 404, not 403"),
                act("penn",          "replace",      "penn's EU",    200,    "own order, own region"),
                act("penn",          "replace",      "ada's EU",     403,    "someone else's order"),
                act("penn",          "replace",      "US",           404,    "outside his regions"),
                act(ENTRA_USER,      "status",       "entra's EU",   200,    "Entra user, own order"),
                act(ENTRA_USER,      "status",       "penn's EU",    403,    "Entra user, penn's order"),
                act("penn",          "status",       "entra's EU",   403,    "penn, the Entra user's order"),
                act("ada",           "status",       "US",           200,    "ADMIN: any order, any region"),
                act("paige",         "status",       "US",           403,    "READER: no write role"),
                // --- delete: ADMIN only ---
                act("ada",           "delete",       "US",           204,    "ADMIN"),
                act("penn",          "delete",       "penn's EU",    403,    "WRITER may not delete, even his own"),
                act("paige",         "delete",       "US",           403,    "READER"),
                // --- region grants admin API: ADMIN only ---
                act("ada",           "list grants",  "-",            200,    "ADMIN"),
                act("ada",           "set grants",   "paige",        200,    "ADMIN"),
                act("penn",          "list grants",  "-",            403,    "WRITER"),
                act("penn",          "set grants",   "penn",         403,    "no one grants themselves regions"),
                act(ENTRA_USER,      "set grants",   ENTRA_USER,     403,    "same for an Entra user"),
                act("paige",         "list grants",  "-",            403,    "READER"),
                act("order-batch",   "list grants",  "-",            403,    "application"),
                act("noah",          "list grants",  "-",            403,    "no role"));
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3} ({4})")
    @MethodSource("actions")
    void whatYouMayDo(String caller, String action, String target, int status, String why) throws Exception {
        MvcResult result = mvc.perform(request(action, target).with(as(caller))).andReturn();

        assertThat(result.getResponse().getStatus()).as(why).isEqualTo(status);
    }

    // =====================================================================================================
    // 3. Bulk: the allowed ids are kept, the rest dropped (@PreFilter)
    // =====================================================================================================

    @Test
    void bulkConfirmKeepsOnlyWhatTheCallerMayChange() throws Exception {
        String body = "[" + ids.get("penn's EU") + "," + ids.get("ada's EU") + "," + ids.get("US") + "]";
        MvcResult result = mvc.perform(post("/api/v1/orders/bulk-confirm").with(as("penn"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String json = result.getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(json, "$.requested")).isEqualTo(3);
        assertThat(JsonPath.<List<Integer>>read(json, "$.confirmed"))
                .containsExactly(ids.get("penn's EU").intValue());   // ada's: not his; US: not his region
    }

    // ---------- helpers ----------

    private MockHttpServletRequestBuilder request(String action, String target) {
        String order = "/api/v1/orders/" + (target.equals("missing") ? 999_999L : ids.getOrDefault(target, -1L));
        return switch (action) {
            case "get" -> get(order);
            case "create" -> post("/api/v1/orders").contentType(MediaType.APPLICATION_JSON).content(
                    "{\"customerName\":\"A\",\"product\":\"B\",\"quantity\":1,\"unitPrice\":1.00,\"region\":\"" + target + "\"}");
            case "status" -> patch(order + "/status").contentType(MediaType.APPLICATION_JSON).content(CONFIRM);
            case "replace" -> put(order).contentType(MediaType.APPLICATION_JSON).content(REPLACE);
            case "delete" -> delete(order);
            case "list grants" -> get("/api/v1/admin/region-grants");
            case "set grants" -> put("/api/v1/admin/region-grants/" + target)
                    .contentType(MediaType.APPLICATION_JSON).content(GRANTS);
            default -> throw new IllegalArgumentException("Unknown action: " + action);
        };
    }

    /** The caller's token as order-service sees it after validation: name, scopes, roles. */
    private static RequestPostProcessor as(String caller) {
        return switch (caller) {
            case "paige" -> token("paige", "openid orders.read orders.write", "READER");
            case "penn" -> token("penn", "openid orders.read orders.write", "WRITER");
            case ENTRA_USER -> token(ENTRA_USER, "openid orders.read orders.write", "WRITER");
            case "ada" -> token("ada", "openid orders.read orders.write", "ADMIN");
            case "noah" -> token("noah", "openid orders.read orders.write");
            case "order-batch" -> token("order-batch", "orders.read", "READER");
            default -> throw new IllegalArgumentException("Unknown caller: " + caller);
        };
    }

    private static RequestPostProcessor token(String subject, String scopes, String... roles) {
        return jwt().jwt(t -> t.subject(subject).claim("scope", scopes).claim("roles", List.of(roles)))
                .authorities(new TokenAuthorities());
    }

    private static Arguments view(String caller, String endpoint, int status, Set<String> regions, boolean masked,
                                  String why) {
        return Arguments.of(caller, endpoint, status, regions, masked, why);
    }

    private static Arguments act(String caller, String action, String target, int status, String why) {
        return Arguments.of(caller, action, target, status, why);
    }

    private long save(String createdBy, Region region) {
        return orders.save(Order.create(CUSTOMER, "Mouse", 1, new BigDecimal("5.00"), region, createdBy)).getId();
    }

    private void grant(String principal, Region... regions) {
        for (Region region : regions) {
            grants.save(RegionGrant.of(principal, region, "test"));
        }
    }
}
