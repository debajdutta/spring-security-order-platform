package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.order.domain.Region;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * One data-access grant: "this caller may see the orders of this region" (table {@code region_grant}).
 * <p>
 * <b>Why in the database, not in the token.</b> The token says who the caller is and their coarse role (READER,
 * WRITER, ADMIN). Which regions they may see is a business entitlement that changes during a session and tends to
 * grow (read in one region, edit in another, valid until a date). Kept here, a change takes effect on the caller's
 * next request, without a new token; and the identity provider stays free of order-domain rules.
 * <p>
 * The table holds grants, not users: a caller exists here only through their grants. {@code principal} is our
 * namespaced identity, exactly what {@link org.springframework.security.core.Authentication#getName() Authentication.getName()} returns: {@code penn} (auth-server) or
 * {@code entra:<oid>} (Microsoft Entra ID), so each issuer's users get their own grants (no account linking).
 * ADMINs need no rows (their role grants all regions); a caller with a role but no rows sees nothing (fail closed).
 * Possible next columns, not built: {@code access_level} (read vs edit per region), {@code valid_until}.
 */
@Entity
@Table(name = "region_grant", uniqueConstraints = @UniqueConstraint(columnNames = {"principal", "region"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
public class RegionGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String principal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Region region;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Who granted it: "seed" for startup data, otherwise the admin's identity. */
    @Column(name = "created_by", nullable = false, length = 150)
    private String createdBy;

    public static RegionGrant of(String principal, Region region, String grantedBy) {
        RegionGrant grant = new RegionGrant();
        grant.principal = principal;
        grant.region = region;
        grant.createdBy = grantedBy;
        return grant;
    }

    @Override
    public String toString() {
        return "RegionGrant{" + principal + " -> " + region + "}";
    }
}
