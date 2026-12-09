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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Single orders (OWASP API1, BOLA): an order outside the caller's regions behaves as if it didn't exist (404, same
 * body as an unknown id); inside, the usual rules apply (ownership → 403). Creating in a region you don't hold → 403.
 * <p>
 * Data: penn's EU order, ada's EU order, a US order. Grants: penn EU, paige US.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class SingleOrderAccessIntegrationTest {

    private static final String CONFIRM = "{\"status\":\"CONFIRMED\"}";
    private static final String REPLACE = """
            {"customerName":"X","product":"Y","quantity":1,"unitPrice":1.00}
            """;

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;

    private long pennsEu;
    private long adasEu;
    private long us;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        grants.deleteAll();
        pennsEu = save("penn", Region.EU);
        adasEu = save("ada", Region.EU);
        us = save("seed", Region.US);
        grants.save(RegionGrant.of("penn", Region.EU, "seed"));
        grants.save(RegionGrant.of("paige", Region.US, "seed"));
    }

    // ---------- Reads: @PostAuthorize ----------

    @Test
    void orderOutsideYourRegionsIsNotFoundLikeAMissingOne(CapturedOutput output) throws Exception {
        MvcResult outOfScope = mvc.perform(get("/api/v1/orders/" + us).with(user("penn", "WRITER")))
                .andExpect(status().isNotFound()).andReturn();
        MvcResult missing = mvc.perform(get("/api/v1/orders/999999").with(user("penn", "WRITER")))
                .andExpect(status().isNotFound()).andReturn();

        // Same answer shape: nothing tells the two apart except the id echoed back
        assertThat(outOfScope.getResponse().getContentAsString().replace(String.valueOf(us), "ID"))
                .isEqualTo(missing.getResponse().getContentAsString().replace("999999", "ID"));
        assertThat(output).contains("Out-of-scope access: user=penn get order " + us + " (region US, allowed regions=[EU]) -> 404");
    }

    @Test
    void orderInYourRegionIsVisible() throws Exception {
        mvc.perform(get("/api/v1/orders/" + adasEu).with(user("penn", "WRITER"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders/" + us).with(user("paige", "READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.region").value("US"));
        mvc.perform(get("/api/v1/orders/" + pennsEu).with(user("paige", "READER"))).andExpect(status().isNotFound());
    }

    @Test
    void adminSeesEveryRegion() throws Exception {
        mvc.perform(get("/api/v1/orders/" + us).with(user("ada", "ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void callerWithoutGrantsSeesNoOrder() throws Exception {
        mvc.perform(get("/api/v1/orders/" + pennsEu).with(user("newbie", "READER"))).andExpect(status().isNotFound());
    }

    // ---------- Changes: @PreAuthorize, 404 outside / 403 inside ----------

    @Test
    void changingAnOrderOutsideYourRegionsIsNotFound() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + us + "/status").with(user("penn", "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/orders/" + us).with(user("penn", "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(REPLACE))
                .andExpect(status().isNotFound());
    }

    @Test
    void inYourRegionOwnershipStillApplies() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + adasEu + "/status").with(user("penn", "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isForbidden());   // visible to penn, so 403 reveals nothing new
        mvc.perform(patch("/api/v1/orders/" + pennsEu + "/status").with(user("penn", "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk());
    }

    @Test
    void adminChangesAnyRegion() throws Exception {
        mvc.perform(patch("/api/v1/orders/" + us + "/status").with(user("ada", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(CONFIRM))
                .andExpect(status().isOk());
    }

    // ---------- Creating: 403 outside your regions ----------

    @Test
    void creatingInARegionYouDontHoldIsForbidden() throws Exception {
        mvc.perform(post("/api/v1/orders").with(user("penn", "WRITER")).contentType(MediaType.APPLICATION_JSON)
                        .content(newOrder("US")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/orders").with(user("penn", "WRITER")).contentType(MediaType.APPLICATION_JSON)
                        .content(newOrder("EU")))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/orders").with(user("ada", "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content(newOrder("APAC")))
                .andExpect(status().isCreated());
    }

    private long save(String createdBy, Region region) {
        return orders.save(Order.create("C", "Mouse", 1, new BigDecimal("5.00"), region, createdBy)).getId();
    }

    private static String newOrder(String region) {
        return "{\"customerName\":\"A\",\"product\":\"B\",\"quantity\":1,\"unitPrice\":1.00,\"region\":\"" + region + "\"}";
    }

    private static RequestPostProcessor user(String subject, String role) {
        return jwt().jwt(t -> t.subject(subject).claim("scope", "openid orders.read orders.write").claim("roles", List.of(role)))
                .authorities(new TokenAuthorities());
    }
}
