package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@link AccessLogFilter}: one line per request with caller, client app, rights and status; never the token. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AccessLogTest {

    @Autowired MockMvc mvc;
    @MockitoBean IssuerJwtDecoders decoders;

    @Test
    void allowedRequestIsLoggedWithCallerClientAndRights(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(paigeViaPostman()));

        assertThat(output).contains("GET /api/v1/orders -> 200")
                .contains("user=paige client=postman roles=[READER] scopes=[orders.read]");
    }

    @Test
    void requestIdFromTheGatewayIsLogged(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(paigeViaPostman())
                .header("X-Request-Id", "4f1c2a9e-0b6d-4c7e-9a51-2d3e8f6b7c10"));

        assertThat(output).contains("user=paige").contains("request=4f1c2a9e-0b6d-4c7e-9a51-2d3e8f6b7c10");
    }

    @Test
    void callWithoutRequestIdLogsDash(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(paigeViaPostman()));

        assertThat(output).contains("GET /api/v1/orders -> 200").contains("request=-");
    }

    @Test
    void forgedRequestIdCannotStartANewLogLine(CapturedOutput output) throws Exception {
        // A direct caller (not through the gateway) can send any value; U+2028 (line separator) passes the request
        // firewall and starts a new line in some log viewers
        mvc.perform(get("/api/v1/orders").with(paigeViaPostman()).header("X-Request-Id", "x\u2028FORGED-LINE"));

        assertThat(output).contains("request=x_FORGED-LINE").doesNotContain("\u2028");
    }

    @Test
    void requestIdRefusedByTheFirewallIsLoggedAsRejected(CapturedOutput output) throws Exception {
        // Control characters: the firewall refuses the value when it is read, after the answer was sent
        mvc.perform(get("/api/v1/orders").with(paigeViaPostman()).header("X-Request-Id", "x\nFORGED-LINE"))
                .andExpect(status().isOk());

        assertThat(output.getAll().lines()).noneMatch(line -> line.startsWith("FORGED-LINE"));
        assertThat(output).contains("user=paige").contains("request=(rejected)");
    }

    @Test
    void deniedRequestIsLoggedWith403(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/v1/orders").with(paigeViaPostman()));

        assertThat(output).contains("POST /api/v1/orders -> 403").contains("user=paige");
    }

    @Test
    void rejectedTokenIsLoggedWith401AndTheReason(CapturedOutput output) throws Exception {
        // A token from our trusted auth-server, but issued for another API
        when(decoders.decode(any(), anyString())).thenThrow(new BadJwtException("The aud claim is not valid"));
        String token = TestTokens.jwt("http://localhost:9000", "t1");

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + token));

        assertThat(output).contains("GET /api/v1/orders -> 401").contains("user=- reason=")
                .contains("The aud claim is not valid")
                .doesNotContain(token);   // the token itself is never logged
    }

    @Test
    void rejectedTokenShowsWhereItClaimsToComeFrom(CapturedOutput output) throws Exception {
        // e.g. an Entra token sent to a service that trusts only our auth-server: "Invalid issuer"
        String token = TestTokens.unsignedJwt("{\"alg\":\"RS256\",\"kid\":\"entra-key-1\"}",
                "{\"iss\":\"https://login.microsoftonline.com/some-tenant/v2.0\",\"oid\":\"secret-ish\"}");

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + token));

        assertThat(output).contains("GET /api/v1/orders -> 401")
                .contains("token(unverified): iss=https://login.microsoftonline.com/some-tenant/v2.0 kid=entra-key-1")
                .doesNotContain(token)          // never the token
                .doesNotContain("secret-ish");  // never other claims
    }

    @Test
    void unreadableRejectedTokenIsSaidSo(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer not-a-jwt"));

        assertThat(output).contains("token(unverified): not a readable JWT");
    }

    @Test
    void unverifiedIssuerCannotForgeLogLines(CapturedOutput output) throws Exception {
        // Whoever sends a rejected token chooses its claims: they are sanitized like everything else
        String token = TestTokens.unsignedJwt("{\"alg\":\"RS256\",\"kid\":\"k\"}", "{\"iss\":\"x\\nFORGED-LINE GET /x -> 200\"}");

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + token));

        assertThat(output.getAll().lines()).noneMatch(line -> line.startsWith("FORGED-LINE"));
        assertThat(output).contains("iss=x_FORGED-LINE");
    }

    @Test
    void claimValuesCannotForgeLogLines(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(jwt().jwt(token -> token.subject("paige\nFORGED-LINE GET /x -> 200")
                        .claim("scope", "orders.read").claim("roles", List.of("READER")))
                .authorities(new TokenAuthorities())));

        assertThat(output.getAll().lines()).noneMatch(line -> line.startsWith("FORGED-LINE"));
        assertThat(output).contains("user=paige_FORGED-LINE");
    }

    @Test
    void requestRejectedByTheFirewallIsLoggedAndAnswered400(CapturedOutput output) throws Exception {
        // e.g. an empty path variable in a client: /api/v1/orders//status. The firewall rejects it before the
        // security filter chain, so without a RequestRejectedHandler it would leave no log line at all
        mvc.perform(patch("/api/v1/orders/1/status").with(request -> {
                    request.setRequestURI("/api/v1/orders//status");
                    return request;
                }))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertThat(output).contains("PATCH /api/v1/orders//status -> 400 rejected by the request firewall");
    }

    @Test
    void healthProbesAreNotLogged(CapturedOutput output) throws Exception {
        mvc.perform(get("/actuator/health"));

        assertThat(output).doesNotContain("/actuator/health ->");
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor paigeViaPostman() {
        return jwt().jwt(token -> token.subject("paige").claim("client_id", "postman")
                        .claim("scope", "orders.read").claim("roles", List.of("READER")))
                .authorities(new TokenAuthorities());
    }
}
