package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import io.github.debajdutta.orderservice.security.user.AppUser;
import io.github.debajdutta.orderservice.security.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The access policy end to end: real users in the database (H2), real BCrypt hashes,
 * real HTTP Basic login through the security filter chain. Nothing about security is mocked.
 *
 *   paige  READER   read and search
 *   penn   WRITER   + create, and change only the orders he created
 *   ada    ADMIN    + change any order, delete, actuator
 *   noah   (none)   nothing (403)
 *   ghost  WRITER   disabled account (401)
 *
 * Also the safety net for the {@link org.springframework.security.access.prepost.PreAuthorize @PreAuthorize} SpEL expressions in OrderService,
 * which the compiler cannot check.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderSecurityIntegrationTest {

    private static final String PASSWORD = "test-password";
    private static final String NEW_ORDER = """
            {"customerName":"Sec Test","product":"Keyboard","quantity":1,"unitPrice":10.00}
            """;
    private static final String CONFIRM = "{\"status\":\"CONFIRMED\"}";

    @Autowired MockMvc mvc;
    @Autowired AppUserRepository users;
    @Autowired OrderRepository orders;
    @Autowired PasswordEncoder passwordEncoder;

    private long pennsOrder;
    private long adasOrder;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        users.deleteAll();
        String hash = passwordEncoder.encode(PASSWORD);
        users.save(AppUser.create("paige", hash, Set.of(Roles.READER)));
        users.save(AppUser.create("penn", hash, Set.of(Roles.WRITER)));
        users.save(AppUser.create("ada", hash, Set.of(Roles.ADMIN)));
        users.save(AppUser.create("noah", hash, Set.of()));
        AppUser ghost = AppUser.create("ghost", hash, Set.of(Roles.WRITER));
        ghost.setEnabled(false);
        users.save(ghost);

        pennsOrder = orders.save(Order.create("C1", "Mouse", 1, new BigDecimal("5.00"), "penn")).getId();
        adasOrder = orders.save(Order.create("C2", "Lamp", 1, new BigDecimal("20.00"), "ada")).getId();
    }

    private static RequestPostProcessor as(String username) {
        return httpBasic(username, PASSWORD);
    }

    // ---------- 401: unknown caller ----------

    @Test
    void noCredentialsGet401WithBasicChallengeAndProblemDetails() throws Exception {
        mvc.perform(get("/api/v1/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("Basic")))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    void wrongPasswordGets401() throws Exception {
        mvc.perform(get("/api/v1/orders").with(httpBasic("penn", "wrong")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void disabledAccountGets401() throws Exception {
        mvc.perform(get("/api/v1/orders").with(as("ghost")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    // ---------- URL rules (coarse gate) ----------

    @Test
    void readerCanReadAndSearchButNotWrite() throws Exception {
        mvc.perform(get("/api/v1/orders").with(as("paige"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders/search?state=open").with(as("paige"))).andExpect(status().isOk());
        mvc.perform(post("/api/v1/orders").with(as("paige")).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    void writerCanReadThanksToRoleHierarchy() throws Exception {
        mvc.perform(get("/api/v1/orders").with(as("penn"))).andExpect(status().isOk());
    }

    @Test
    void writerCreatesAndIsRecordedAsCreator() throws Exception {
        mvc.perform(post("/api/v1/orders").with(as("penn")).contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value("penn"))
                .andExpect(jsonPath("$.updatedBy").value("penn"));
    }

    @Test
    void writerCannotDelete() throws Exception {
        mvc.perform(delete("/api/v1/orders/" + pennsOrder).with(as("penn"))).andExpect(status().isForbidden());
    }

    @Test
    void userWithoutRoleIsForbidden() throws Exception {
        mvc.perform(get("/api/v1/orders").with(as("noah"))).andExpect(status().isForbidden());
    }

    @Test
    void actuatorDetailsAreAdminOnly() throws Exception {
        mvc.perform(get("/actuator/info").with(as("paige"))).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/info").with(as("ada"))).andExpect(status().isOk());
    }

    @Test
    void unlistedPathsAreDenied() throws Exception {
        mvc.perform(get("/api/v1/not-an-endpoint").with(as("ada"))).andExpect(status().isForbidden());
    }

    // ---------- Method security: ownership rule (@PreAuthorize in OrderService) ----------

    @Test
    void writerCanChangeStatusOfOwnOrder() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(as("penn"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedBy").value("penn"));
    }

    @Test
    void writerCannotChangeSomeoneElsesOrder() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + adasOrder + "/status").with(as("penn"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
        mvc.perform(put("/api/v1/orders/" + adasOrder).with(as("penn"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_ORDER))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanChangeAnyOrderAndDelete() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + pennsOrder + "/status").with(as("ada"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdBy").value("penn"))
                .andExpect(jsonPath("$.updatedBy").value("ada"));
        mvc.perform(delete("/api/v1/orders/" + pennsOrder).with(as("ada"))).andExpect(status().isNoContent());
    }

    @Test
    void missingOrderIs404NotForbidden() throws Exception {
        mvc.perform(patch("/api/v1/orders/999999/status").with(as("penn"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isNotFound());
    }
}
