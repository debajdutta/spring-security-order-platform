package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.common.web.CurrentActorProvider;
import io.github.debajdutta.orderservice.order.domain.Region;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Managing region grants (admins only): view, replace, remove. A change takes effect on the affected caller's next
 * request, because their scope is read from the table on every request ({@link RegionGrantDataScopeProvider}).
 * <p>
 * <b>Who may:</b> the URL rule already requires ADMIN plus the {@code orders.write} scope; every method here also
 * carries {@link PreAuthorize @PreAuthorize}{@code ("hasRole('ADMIN')")} (defence in depth: if the URL rule is ever
 * loosened by mistake, the service still refuses).
 * <p>
 * <b>Audit:</b> every change writes one line on the logger {@value #AUDIT_LOGGER} with the admin, the caller and the
 * old and new set, and each new grant records the admin in {@code created_by}. Not built: maker-checker (a second
 * admin approving a change).
 */
@Service
@RequiredArgsConstructor
public class RegionGrantService {

    static final String AUDIT_LOGGER = "io.github.debajdutta.orderservice.audit";
    private static final Logger audit = LoggerFactory.getLogger(AUDIT_LOGGER);

    private final RegionGrantRepository grants;
    private final CurrentActorProvider actor;

    /** Every caller with at least one grant, sorted by identity. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<RegionGrants> list() {
        Map<String, Set<Region>> byPrincipal = new TreeMap<>();
        grants.findAll().forEach(grant -> byPrincipal
                .computeIfAbsent(grant.getPrincipal(), p -> EnumSet.noneOf(Region.class)).add(grant.getRegion()));
        return byPrincipal.entrySet().stream()
                .map(e -> new RegionGrants(e.getKey(), List.copyOf(e.getValue()))).toList();
    }

    /** One caller's grants; none = an empty list (not an error: a caller isn't stored anywhere else). */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public RegionGrants get(String principal) {
        return new RegionGrants(principal, List.copyOf(regionsOf(principal)));
    }

    /**
     * Sets the caller's grants to exactly {@code regions} (idempotent; empty removes all). Only the difference is
     * written: grants that stay keep their original {@code created_by} and {@code created_at}.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public RegionGrants replace(String principal, Collection<Region> regions) {
        Set<Region> before = regionsOf(principal);
        Set<Region> after = regions.isEmpty() ? EnumSet.noneOf(Region.class) : EnumSet.copyOf(regions);
        if (!before.equals(after)) {
            String admin = actor.currentActor();
            grants.deleteAll(grants.findByPrincipal(principal).stream()
                    .filter(grant -> !after.contains(grant.getRegion())).toList());
            after.stream().filter(region -> !before.contains(region))
                    .forEach(region -> grants.save(RegionGrant.of(principal, region, admin)));
            audit.info("Region grants {} by {}: {} {} -> {}", after.isEmpty() ? "removed" : "changed",
                    LogSafe.value(admin), LogSafe.value(principal), before, after);
        }
        return new RegionGrants(principal, List.copyOf(after));
    }

    /** Removes all of the caller's grants (offboarding). */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void remove(String principal) {
        replace(principal, Set.of());
    }

    private Set<Region> regionsOf(String principal) {
        return grants.findByPrincipal(principal).stream().map(RegionGrant::getRegion)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Region.class)));
    }
}
