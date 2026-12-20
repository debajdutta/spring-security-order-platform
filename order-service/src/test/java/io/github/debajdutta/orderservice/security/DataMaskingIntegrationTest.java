package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Field-level access (OWASP API3): a READER sees the customer's name masked everywhere it appears; WRITER and ADMIN
 * see it in full. A READER may not filter or sort by it either (that would reveal it). Employees' identities
 * (createdBy) stay visible.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class DataMaskingIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;
    @Autowired LoggingSystem loggingSystem;

    private long order;

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        grants.deleteAll();
        order = orders.save(Order.create("Jane Doe", "Mouse", 1, new BigDecimal("5.00"), Region.EU, "penn")).getId();
        for (String principal : List.of("paige", "penn", "order-batch")) {
            grants.save(RegionGrant.of(principal, Region.EU, "test"));
        }
    }

    @Test
    void readerSeesTheNameMaskedEverywhere() throws Exception {
        RequestPostProcessor paige = user("paige", "READER");
        mvc.perform(get("/api/v1/orders/" + order).with(paige))
                .andExpect(jsonPath("$.customerName").value("J*** D***"))
                .andExpect(jsonPath("$.createdBy").value("penn"));   // employees' identities stay visible
        mvc.perform(get("/api/v1/orders").with(paige))
                .andExpect(jsonPath("$.content[*].customerName", everyItem(is("J*** D***"))));
        mvc.perform(get("/api/v1/orders/search").with(paige))
                .andExpect(jsonPath("$.results[*].customer", everyItem(is("J*** D***"))));
        mvc.perform(get("/api/v1/orders/recent").with(paige))
                .andExpect(jsonPath("$[*].customerName", everyItem(is("J*** D***"))));
    }

    @Test
    void writerAndAdminSeeTheName() throws Exception {
        mvc.perform(get("/api/v1/orders/" + order).with(user("penn", "WRITER")))
                .andExpect(jsonPath("$.customerName").value("Jane Doe"));
        mvc.perform(get("/api/v1/orders/" + order).with(user("ada", "ADMIN")))   // role hierarchy: ADMIN > WRITER
                .andExpect(jsonPath("$.customerName").value("Jane Doe"));
    }

    @Test
    void applicationWithReaderRoleSeesItMasked() throws Exception {
        mvc.perform(get("/api/v1/orders").with(user("order-batch", "READER")))
                .andExpect(jsonPath("$.content[0].customerName").value("J*** D***"));
    }

    @Test
    void readerMayNotFilterOrSortByTheMaskedField(CapturedOutput output) throws Exception {
        RequestPostProcessor paige = user("paige", "READER");
        mvc.perform(get("/api/v1/orders/search?customer=jane").with(paige)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/orders/search?orderBy=customer").with(paige)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/orders?sort=customerName,asc").with(paige)).andExpect(status().isForbidden());
        assertThat(output).contains("Reader paige tried to filter or sort by customer -> 403");

        mvc.perform(get("/api/v1/orders/search?customer=jane").with(user("penn", "WRITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paging.totalMatches").value(1));
    }

    @Test
    void theNameNeverAppearsInTheLog(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders/" + order).with(user("penn", "WRITER"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/orders/" + order).with(user("paige", "READER"))).andExpect(status().isOk());

        assertThat(output).doesNotContain("Jane Doe");
    }

    /**
     * Search terms are personal data or free text: even with DEBUG on (as in the debug profile), the log says which
     * filters were used ({@code customer=<given>}, {@code item=<given>}), never what was typed. Who searched is the
     * access line's {@code user=}.
     */
    @Test
    void searchTermsNeverAppearInTheDebugLog(CapturedOutput output) throws Exception {
        String searchPackage = "io.github.debajdutta.orderservice.order.search";
        loggingSystem.setLogLevel(searchPackage, LogLevel.DEBUG);
        try {
            mvc.perform(get("/api/v1/orders/search?customer=jane&item=Mou").with(user("penn", "WRITER")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.paging.totalMatches").value(1));
        } finally {
            loggingSystem.setLogLevel(searchPackage, null);   // back to the configured level for the other tests
        }

        assertThat(output).contains("Order search OrderSearchCriteria[customer=<given>, item=<given>,")
                .contains("-> 1 of 1 matches")
                .doesNotContainIgnoringCase("jane")
                .doesNotContain("Mou");   // case-sensitive: "mou" is part of everyday words
    }

    private static RequestPostProcessor user(String subject, String role) {
        return jwt().jwt(t -> t.subject(subject).claim("scope", "openid orders.read orders.write").claim("roles", List.of(role)))
                .authorities(new TokenAuthorities());
    }
}
