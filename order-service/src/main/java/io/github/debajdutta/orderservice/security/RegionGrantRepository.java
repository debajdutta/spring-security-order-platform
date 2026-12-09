package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/** Region grants by caller (see {@link RegionGrant}). */
public interface RegionGrantRepository extends JpaRepository<RegionGrant, Long> {

    List<RegionGrant> findByPrincipal(String principal);

    boolean existsByPrincipalAndRegion(String principal, Region region);

    /** How many different callers have at least one grant (for the startup log). */
    @Query("select count(distinct g.principal) from RegionGrant g")
    long countPrincipals();
}
