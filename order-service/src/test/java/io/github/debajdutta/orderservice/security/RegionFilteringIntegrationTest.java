package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Order;
import io.github.debajdutta.orderservice.order.domain.OrderStatus;
import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Lists and search show only the caller's regions, filtered in the query (paging and totals count only visible
 * orders); plus the two method-security filter annotations and their limits: {@link org.springframework.security.access.prepost.PostFilter @PostFilter} on
 * {@code /recent}, {@link org.springframework.security.access.prepost.PreFilter @PreFilter} on {@code /bulk-confirm}.
 * <p>
 * Data: 6 orders, EU x2 (one penn's), US x3, APAC x1. Grants: paige US, penn EU. ada (ADMIN) needs none.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RegionFilteringIntegrationTest {

    private static final String FULL_APP = "openid orders.read orders.write";

    @Autowired MockMvc mvc;
    @Autowired OrderRepository orders;
    @Autowired RegionGrantRepository grants;

    private final List<Long> ids = new ArrayList<>();

    @BeforeEach
    void setUp() {
        orders.deleteAll();
        grants.deleteAll();
        ids.clear();
        save("penn", Region.EU);
        save("ada", Region.EU);
        save("seed", Region.US);
        save("seed", Region.US);
        save("seed", Region.US);
        save("seed", Region.APAC);
        grants.save(RegionGrant.of("paige", Region.US, "seed"));
        grants.save(RegionGrant.of("penn", Region.EU, "seed"));
    }

    // ---------- Lists: filtered in the query ----------

    @Test
    void readerSeesOnlyHerRegionWithMatchingTotals() throws Exception {
        mvc.perform(get("/api/v1/orders").with(user("paige", "READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.content[*].region", everyItem(is("US"))));
    }

    @Test
    void pagingCountsOnlyVisibleOrders() throws Exception {
        mvc.perform(get("/api/v1/orders?size=2&page=0").with(user("paige", "READER")))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3));
        mvc.perform(get("/api/v1/orders?size=2&page=1").with(user("paige", "READER")))
                .andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    void eachCallerSeesTheirOwnRegions() throws Exception {
        mvc.perform(get("/api/v1/orders").with(user("penn", "WRITER")))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].region", everyItem(is("EU"))));
        mvc.perform(get("/api/v1/orders").with(user("ada", "ADMIN")))   // ADMIN: every region, no grants needed
                .andExpect(jsonPath("$.totalElements").value(6));
    }

    @Test
    void callerWithoutGrantsGetsAnEmptyListNot403() throws Exception {
        mvc.perform(get("/api/v1/orders").with(user("newbie", "READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", empty()))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void statusFilterCombinesWithRegion() throws Exception {
        Order shipped = orders.findById(ids.get(2)).orElseThrow();   // a US order
        shipped.setStatus(OrderStatus.SHIPPED);
        orders.save(shipped);

        mvc.perform(get("/api/v1/orders?status=CREATED").with(user("paige", "READER")))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void grantChangeShowsOnTheNextRequest() throws Exception {
        RequestPostProcessor paige = user("paige", "READER");
        mvc.perform(get("/api/v1/orders").with(paige)).andExpect(jsonPath("$.totalElements").value(3));

        grants.save(RegionGrant.of("paige", Region.EU, "ada"));

        mvc.perform(get("/api/v1/orders").with(paige)).andExpect(jsonPath("$.totalElements").value(5));
    }

    // ---------- Search: same filter, data and count query ----------

    @Test
    void searchIsFilteredToo() throws Exception {
        mvc.perform(get("/api/v1/orders/search").with(user("paige", "READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[*].region", everyItem(is("US"))))
                .andExpect(jsonPath("$.paging.totalMatches").value(3));
        mvc.perform(get("/api/v1/orders/search").with(user("newbie", "READER")))
                .andExpect(jsonPath("$.results", empty()))
                .andExpect(jsonPath("$.paging.totalMatches").value(0));
    }

    // ---------- @PostFilter: correct, but filters after loading ----------

    @Test
    void recentIsPostFilteredAndShowsTheLimit() throws Exception {
        // 10 more APAC orders: now the 10 newest are all APAC
        for (int i = 0; i < 10; i++) {
            save("seed", Region.APAC);
        }
        // paige has 3 US orders, but none is among the 10 newest: @PostFilter leaves nothing.
        // This is why lists filter in the query instead ("my newest orders" is not "the visible part of the newest").
        mvc.perform(get("/api/v1/orders/recent").with(user("paige", "READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", empty()));
        mvc.perform(get("/api/v1/orders/recent").with(user("ada", "ADMIN")))
                .andExpect(jsonPath("$", hasSize(10)));
    }

    @Test
    void recentShowsOnlyTheCallersRegions() throws Exception {
        mvc.perform(get("/api/v1/orders/recent").with(user("penn", "WRITER")))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].region", everyItem(is("EU"))));
    }

    // ---------- @PreFilter: the request list is reduced before the method runs ----------

    @Test
    void bulkConfirmDropsWhatTheCallerMayNotChange() throws Exception {
        long pennsEu = ids.get(0), adasEu = ids.get(1), us = ids.get(2);
        // penn may change only his own order in his region: ada's EU order (not his) and the US order are dropped
        mvc.perform(post("/api/v1/orders/bulk-confirm").with(user("penn", "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content("[" + pennsEu + "," + adasEu + "," + us + "]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested").value(3))
                .andExpect(jsonPath("$.confirmed", contains((int) pennsEu)));
        assertThat(orders.findById(adasEu).orElseThrow().getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(orders.findById(us).orElseThrow().getStatus()).isEqualTo(OrderStatus.CREATED);
    }

    @Test
    void bulkConfirmAsAdminConfirmsAllRegions() throws Exception {
        mvc.perform(post("/api/v1/orders/bulk-confirm").with(user("ada", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("[" + ids.get(1) + "," + ids.get(2) + "]"))
                .andExpect(jsonPath("$.confirmed", hasSize(2)));
    }

    @Test
    void readerMayNotBulkConfirm() throws Exception {
        mvc.perform(post("/api/v1/orders/bulk-confirm").with(user("paige", "READER"))
                        .contentType(MediaType.APPLICATION_JSON).content("[" + ids.get(2) + "]"))
                .andExpect(status().isForbidden());   // URL rule: write needs WRITER
    }

    private void save(String createdBy, Region region) {
        ids.add(orders.save(Order.create("C", "Mouse", 1, new BigDecimal("5.00"), region, createdBy)).getId());
    }

    private static RequestPostProcessor user(String subject, String role) {
        return jwt().jwt(t -> t.subject(subject).claim("scope", FULL_APP).claim("roles", List.of(role)))
                .authorities(new TokenAuthorities());
    }
}
