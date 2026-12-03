package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** {@link AccessLogFilter}: one line per request with caller, client app, rights and status; never the token. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AccessLogTest {

    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void allowedRequestIsLoggedWithCallerClientAndRights(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(paigeViaPostman()));

        assertThat(output).contains("GET /api/v1/orders -> 200")
                .contains("sub=paige client=postman roles=[READER] scopes=[orders.read]");
    }

    @Test
    void deniedRequestIsLoggedWith403(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/v1/orders").with(paigeViaPostman()));

        assertThat(output).contains("POST /api/v1/orders -> 403").contains("sub=paige");
    }

    @Test
    void rejectedTokenIsLoggedWith401AndTheReason(CapturedOutput output) throws Exception {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("The aud claim is not valid"));

        mvc.perform(get("/api/v1/orders").header("Authorization", "Bearer some.signed.token"));

        assertThat(output).contains("GET /api/v1/orders -> 401").contains("sub=- reason=")
                .contains("The aud claim is not valid")
                .doesNotContain("some.signed.token");   // the token itself is never logged
    }

    @Test
    void claimValuesCannotForgeLogLines(CapturedOutput output) throws Exception {
        mvc.perform(get("/api/v1/orders").with(jwt().jwt(token -> token.subject("paige\nFORGED-LINE GET /x -> 200")
                        .claim("scope", "orders.read").claim("roles", List.of("READER")))
                .authorities(new TokenAuthorities())));

        assertThat(output.getAll().lines()).noneMatch(line -> line.startsWith("FORGED-LINE"));
        assertThat(output).contains("sub=paige_FORGED-LINE");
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
