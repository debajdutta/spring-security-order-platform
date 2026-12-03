package io.github.debajdutta.orderservice.security;

import io.github.debajdutta.orderservice.common.web.CurrentActorProvider;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Who is acting, for createdBy / updatedBy: the user Spring Security authenticated for this request.
 *
 * During a request Spring Security stores the authenticated user in the
 * {@link org.springframework.security.core.context.SecurityContext SecurityContext}, reachable through
 * {@link org.springframework.security.core.context.SecurityContextHolder SecurityContextHolder} (a per-thread holder), so any code can ask
 * "who is calling?" without passing the user around.
 * OrderService only depends on the CurrentActorProvider interface, so how the actor is determined
 * can change without any change in business code.
 */
@Component
public class SecurityContextActorProvider implements CurrentActorProvider {

    @Override
    public String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            // No user: work not triggered by a request (e.g. startup seeders)
            return "system";
        }
        return auth.getName(); // the token's subject ("sub"), e.g. "penn"
    }
}
