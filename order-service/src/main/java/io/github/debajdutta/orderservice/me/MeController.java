package io.github.debajdutta.orderservice.me;

import io.github.debajdutta.orderservice.order.domain.Region;
import io.github.debajdutta.orderservice.security.DataScope;
import io.github.debajdutta.orderservice.security.DataScopeProvider;
import io.github.debajdutta.orderservice.security.TrustedIssuersProperties;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * {@code GET /api/v1/me}: who the API thinks you are and what you may see. For checking and debugging: the caller's
 * identity ({@code penn}, {@code entra:<oid>}), the issuer, the effective roles and scopes after mapping, and the data
 * scope (granted regions, or all for an ADMIN). Needs only a valid token: every authenticated caller may ask about
 * themselves, and nothing here is about anyone else.
 */
@RestController
@RequestMapping("/api/{version}/me")
public class MeController {

    private final DataScopeProvider dataScope;
    private final Map<String, String> issuerNames;

    public MeController(DataScopeProvider dataScope, TrustedIssuersProperties issuers) {
        this.dataScope = dataScope;
        this.issuerNames = issuers.issuers().entrySet().stream()
                .filter(e -> e.getValue().issuerUri() != null)
                .collect(Collectors.toMap(e -> e.getValue().issuerUri(), Map.Entry::getKey));
    }

    @GetMapping(version = "1")
    public MeResponse me(Authentication authentication) {
        String issuer = null;
        if (authentication instanceof JwtAuthenticationToken token) {
            String iss = token.getToken().getClaimAsString("iss");
            issuer = iss == null ? null : issuerNames.getOrDefault(iss, iss);
        }
        DataScope scope = dataScope.current();
        return new MeResponse(authentication.getName(), issuer, withPrefix(authentication, "ROLE_"),
                withPrefix(authentication, "SCOPE_"), List.copyOf(new TreeSet<>(scope.regions())), scope.unrestricted());
    }

    private static List<String> withPrefix(Authentication auth, String prefix) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(prefix)).map(a -> a.substring(prefix.length())).sorted().toList();
    }

    /**
     * @param regions      the regions the caller may see (all of them when {@code unrestricted})
     * @param unrestricted true for an ADMIN: every region, without grants
     */
    public record MeResponse(String user, String issuer, List<String> roles, List<String> scopes,
                             List<Region> regions, boolean unrestricted) {
    }
}
