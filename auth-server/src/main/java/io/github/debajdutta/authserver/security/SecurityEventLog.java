package io.github.debajdutta.authserver.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * Security events of the authorization server, one line each, on the logger {@value #LOGGER}:
 * <pre>
 * INFO  Sign-in succeeded: user=paige
 * WARN  Sign-in failed: user=paige reason=Bad credentials
 * WARN  Authentication failed: principal=order-batch type=OAuth2ClientAuthenticationToken reason=...
 * INFO  Access token issued: sub=paige client=postman grant=authorization_code aud=[order-service] scopes=[...] roles=[READER]
 * </pre>
 * Why: who signed in, who failed (possible password guessing: WARN), and who received which rights for which
 * API are the events you need when debugging a "why can't I..." and for an audit trail.
 * <p>
 * Spring Security publishes {@link AuthenticationSuccessEvent} and {@link AbstractAuthenticationFailureEvent}
 * subclasses through Spring Boot's {@link org.springframework.security.authentication.AuthenticationEventPublisher
 * AuthenticationEventPublisher}; we only listen. Token issuance is logged by {@link TokenClaimsConfig}, the last
 * step before a token is signed. Passwords and tokens are never logged; every value goes through {@link LogSafe}.
 */
@Component
public class SecurityEventLog {

	static final String LOGGER = "io.github.debajdutta.authserver.audit";
	static final Logger log = LoggerFactory.getLogger(LOGGER);

	@EventListener
	void onSuccess(AuthenticationSuccessEvent event) {
		// Users signing in through the login form; client and bearer-token authentications are too frequent to log
		if (event.getAuthentication() instanceof UsernamePasswordAuthenticationToken) {
			log.info("Sign-in succeeded: user={}", LogSafe.value(event.getAuthentication().getName()));
		}
	}

	@EventListener
	void onFailure(AbstractAuthenticationFailureEvent event) {
		if (event.getAuthentication() instanceof UsernamePasswordAuthenticationToken) {
			// the username was typed by the caller: sanitize it (it could contain a forged log line)
			log.warn("Sign-in failed: user={} reason={}", LogSafe.value(event.getAuthentication().getName()),
					LogSafe.value(event.getException().getMessage()));
		}
		else {
			log.warn("Authentication failed: principal={} type={} reason={}", LogSafe.value(event.getAuthentication().getName()),
					event.getAuthentication().getClass().getSimpleName(), LogSafe.value(event.getException().getMessage()));
		}
	}

	/** Called by {@link TokenClaimsConfig} once the claims of an access token are final. */
	static void accessTokenIssued(String subject, String client, String grant, Collection<String> audience,
			Collection<String> scopes, Collection<String> roles) {
		log.info("Access token issued: sub={} client={} grant={} aud={} scopes={} roles={}",
				LogSafe.value(subject), LogSafe.value(client), LogSafe.value(grant), LogSafe.value(audience),
				LogSafe.value(scopes), LogSafe.value(roles));
	}
}
