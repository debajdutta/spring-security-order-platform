package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.Set;

/**
 * The caller's data scope from the {@link RegionGrant} table, for the caller in the
 * {@link org.springframework.security.core.context.SecurityContext SecurityContext}:
 * <ul>
 *   <li>ADMIN (role from the token) → all regions, no lookup: the coarse role short-circuits;</li>
 *   <li>anyone else → the regions granted to {@link org.springframework.security.core.Authentication#getName() Authentication.getName()} ({@code penn}, {@code entra:<oid>});
 *       no grants → nothing;</li>
 *   <li>no authenticated caller → nothing.</li>
 * </ul>
 * Looked up on every call, so a changed grant counts on the caller's next request (no cache; one small indexed query).
 */
@Slf4j
@Component("dataScope")   // named for SpEL: @dataScope.current() in @PostFilter / @PreAuthorize
@RequiredArgsConstructor
public class RegionGrantDataScopeProvider implements DataScopeProvider {

    private static final String ADMIN_AUTHORITY = "ROLE_" + Roles.ADMIN;

    private final RegionGrantRepository grants;

    @Override
    @Transactional(readOnly = true)
    public DataScope current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return DataScope.NONE;
        }
        if (auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(ADMIN_AUTHORITY::equals)) {
            log.debug("Data scope for {}: all regions (ADMIN)", LogSafe.value(auth.getName()));
            return DataScope.ALL;
        }
        Set<Region> regions = EnumSet.noneOf(Region.class);
        grants.findByPrincipal(auth.getName()).forEach(grant -> regions.add(grant.getRegion()));
        DataScope scope = DataScope.of(regions);
        log.debug("Data scope for {}: {}", LogSafe.value(auth.getName()), scope);
        return scope;
    }
}
