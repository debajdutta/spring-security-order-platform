package io.github.debajdutta.orderservice.me;

import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.security.RegionGrant;
import io.github.debajdutta.orderservice.security.RegionGrantRepository;
import io.github.debajdutta.orderservice.security.TokenAuthorities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /api/v1/me}: the caller's identity, rights and data scope, for any valid token. */
@SpringBootTest
@AutoConfigureMockMvc
class MeControllerIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired RegionGrantRepository grants;

    @BeforeEach
    void setUp() {
        grants.deleteAll();
        grants.save(RegionGrant.of("paige", Region.US, "seed"));
    }

    @Test
    void readerSeesHerRegions() throws Exception {
        mvc.perform(get("/api/v1/me").with(token("paige", "READER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user").value("paige"))
                .andExpect(jsonPath("$.roles", contains("READER")))
                .andExpect(jsonPath("$.regions", contains("US")))
                .andExpect(jsonPath("$.unrestricted").value(false));
    }

    @Test
    void adminSeesAllRegions() throws Exception {
        mvc.perform(get("/api/v1/me").with(token("ada", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions", contains("EU", "US", "APAC")))
                .andExpect(jsonPath("$.unrestricted").value(true));
    }

    @Test
    void callerWithoutGrantsSeesNoRegions() throws Exception {
        // A valid token is enough to ask; noah has no role and no grants
        mvc.perform(get("/api/v1/me").with(token("noah")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions", empty()));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }

    private static RequestPostProcessor token(String subject, String... roles) {
        return jwt().jwt(t -> {
                    t.subject(subject).claim("scope", "openid orders.read");
                    if (roles.length > 0) {
                        t.claim("roles", List.of(roles));
                    }
                })
                .authorities(new TokenAuthorities());
    }
}
