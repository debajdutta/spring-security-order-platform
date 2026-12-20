package io.github.debajdutta.orderservice.inventory;

import java.util.List;

import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import io.github.debajdutta.orderservice.security.RegionGrant;
import io.github.debajdutta.orderservice.security.RegionGrantRepository;
import io.github.debajdutta.orderservice.security.TokenAuthorities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Creating an order with the stock check in the flow (phase 7): in stock → 201, not enough → 409, inventory unusable →
 * 503 with Retry-After, and no order saved unless the check passed. The check itself is {@link FakeStockCheck} here;
 * the real HTTP call is tested in {@link InventoryStockCheckTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderStockCheckIntegrationTest {

    private static final String ORDER_EU = """
            {"customerName":"Test User","product":"Wireless Mouse","quantity":2,"unitPrice":29.99,"region":"EU"}
            """;
    private static final String ORDER_US = """
            {"customerName":"Test User","product":"Wireless Mouse","quantity":2,"unitPrice":29.99,"region":"US"}
            """;

    @Autowired MockMvc mvc;
    @Autowired FakeStockCheck stock;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        grants.deleteAll();
        grants.save(RegionGrant.of("penn", Region.EU, "test"));
        stock.reset();
    }

    @AfterEach
    void tearDown() {
        stock.reset();   // other test classes share this context: back to "in stock"
    }

    @Test
    void inStockCreatesTheOrder() throws Exception {
        mvc.perform(post("/api/v1/orders").with(penn()).contentType(MediaType.APPLICATION_JSON).content(ORDER_EU))
                .andExpect(status().isCreated());
        assertThat(stock.calls()).isEqualTo(1);
        assertThat(orders.count()).isEqualTo(1);
    }

    @Test
    void notEnoughStockIs409AndNoOrder() throws Exception {
        stock.mode(FakeStockCheck.Mode.NOT_ENOUGH);
        mvc.perform(post("/api/v1/orders").with(penn()).contentType(MediaType.APPLICATION_JSON).content(ORDER_EU))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Not enough stock for this product."));
        assertThat(orders.count()).isZero();
    }

    @Test
    void inventoryUnavailableIs503WithRetryAfterAndNoOrder() throws Exception {
        stock.mode(FakeStockCheck.Mode.UNAVAILABLE);
        mvc.perform(post("/api/v1/orders").with(penn()).contentType(MediaType.APPLICATION_JSON).content(ORDER_EU))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.title").value("Stock check unavailable"))
                .andExpect(jsonPath("$.detail").value("Stock can't be checked right now. Please try again in a moment."));
        assertThat(orders.count()).isZero();
    }

    @Test
    void regionRuleIsCheckedBeforeStock() throws Exception {
        // penn may create only in EU: 403, and inventory-service is never asked (nothing to learn about stock)
        mvc.perform(post("/api/v1/orders").with(penn()).contentType(MediaType.APPLICATION_JSON).content(ORDER_US))
                .andExpect(status().isForbidden());
        assertThat(stock.calls()).isZero();
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor penn() {
        return jwt().jwt(t -> t.subject("penn").claim("scope", "openid orders.read orders.write")
                        .claim("roles", List.of("WRITER")))
                .authorities(new TokenAuthorities());
    }
}
