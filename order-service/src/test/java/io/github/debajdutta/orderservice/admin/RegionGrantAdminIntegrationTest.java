package io.github.debajdutta.orderservice.admin;

import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.security.RegionGrant;
import io.github.debajdutta.orderservice.security.RegionGrantRepository;
import io.github.debajdutta.orderservice.security.TokenAuthorities;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The admin API for region grants: only an ADMIN through an app with the write scope may change them, and a change
 * counts on the affected caller's next request (same token, no new login).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class RegionGrantAdminIntegrationTest {

    private static final String FULL_APP = "openid orders.read orders.write";
    private static final String READ_ONLY_APP = "openid orders.read";

    @Autowired MockMvc mvc;
    @Autowired RegionGrantRepository grants;

    @BeforeEach
    void setUp() {
        grants.deleteAll();
        grants.save(RegionGrant.of("paige", Region.US, "seed"));
    }

    @Test
    void adminChangesGrantsAndTheCallerSeesItOnHerNextRequest(CapturedOutput output) throws Exception {
        RequestPostProcessor paige = token("paige", FULL_APP, "READER");   // one token for the whole test
        mvc.perform(get("/api/v1/me").with(paige)).andExpect(jsonPath("$.regions", contains("US")));

        mvc.perform(put("/api/v1/admin/region-grants/paige").with(ada()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regions\":[\"US\",\"EU\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.principal").value("paige"))
                .andExpect(jsonPath("$.regions", contains("EU", "US")));

        // Same token: the grant counts at once
        mvc.perform(get("/api/v1/me").with(paige)).andExpect(jsonPath("$.regions", contains("EU", "US")));
        assertThat(output).contains("Region grants changed by ada: paige [US] -> [EU, US]");
        assertThat(grants.findByPrincipal("paige")).extracting(RegionGrant::getRegion, RegionGrant::getCreatedBy)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(Region.US, "seed"),
                        org.assertj.core.groups.Tuple.tuple(Region.EU, "ada"));   // kept grants keep their origin
    }

    @Test
    void listAndGetShowTheGrants() throws Exception {
        grants.save(RegionGrant.of("penn", Region.EU, "seed"));

        mvc.perform(get("/api/v1/admin/region-grants").with(ada()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].principal").value("paige"))
                .andExpect(jsonPath("$[1].principal").value("penn"))
                .andExpect(jsonPath("$[1].regions", contains("EU")));
        mvc.perform(get("/api/v1/admin/region-grants/nobody").with(ada()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions", empty()));   // no grants is not an error
    }

    @Test
    void entraIdentitiesWorkInThePath() throws Exception {
        mvc.perform(put("/api/v1/admin/region-grants/entra:8ae0c3ca-ca19-4607-9f82-eb72339a9da9").with(ada())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"regions\":[\"EU\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.principal").value("entra:8ae0c3ca-ca19-4607-9f82-eb72339a9da9"));
        assertThat(grants.findByPrincipal("entra:8ae0c3ca-ca19-4607-9f82-eb72339a9da9")).hasSize(1);
    }

    @Test
    void emptySetAndDeleteRemoveAll(CapturedOutput output) throws Exception {
        mvc.perform(put("/api/v1/admin/region-grants/paige").with(ada()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regions\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions", empty()));
        assertThat(output).contains("Region grants removed by ada: paige [US] -> []");

        grants.save(RegionGrant.of("paige", Region.US, "seed"));
        mvc.perform(delete("/api/v1/admin/region-grants/paige").with(ada())).andExpect(status().isNoContent());
        assertThat(grants.findByPrincipal("paige")).isEmpty();
    }

    // ---------- Who may not ----------

    @Test
    void nonAdminsAreForbidden() throws Exception {
        mvc.perform(put("/api/v1/admin/region-grants/paige").with(token("penn", FULL_APP, "WRITER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"regions\":[\"EU\"]}"))
                .andExpect(status().isForbidden());
        // ...not even to give herself more
        mvc.perform(put("/api/v1/admin/region-grants/paige").with(token("paige", FULL_APP, "READER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"regions\":[\"EU\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/region-grants").with(token("penn", FULL_APP, "WRITER")))
                .andExpect(status().isForbidden());
        assertThat(grants.findByPrincipal("paige")).extracting(RegionGrant::getRegion).containsExactly(Region.US);
    }

    @Test
    void adminThroughReadOnlyAppIsForbidden() throws Exception {
        // The app was granted only orders.read: even an admin can't change grants through it
        mvc.perform(put("/api/v1/admin/region-grants/paige").with(token("ada", READ_ONLY_APP, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"regions\":[\"EU\"]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/v1/admin/region-grants")).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownRegionOrMissingListIs400() throws Exception {
        mvc.perform(put("/api/v1/admin/region-grants/paige").with(ada()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regions\":[\"MARS\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/admin/region-grants/paige").with(ada()).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    private static RequestPostProcessor ada() {
        return token("ada", FULL_APP, "ADMIN");
    }

    private static RequestPostProcessor token(String subject, String scopes, String... roles) {
        return jwt().jwt(t -> t.subject(subject).claim("scope", scopes).claim("roles", List.of(roles)))
                .authorities(new TokenAuthorities());
    }
}
