package io.github.debajdutta.authserver.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

/**
 * Registered clients, authorizations and consents are kept in the auth-server's database ({@code auth_db}), in
 * Spring Security's three standard tables (created by {@code schema.sql}):
 * <pre>
 *   oauth2_registered_client      the client applications: postman, order-batch (see {@link DemoClientSeeder})
 *   oauth2_authorization          one row per grant: authorization codes, access/ID/refresh tokens, PKCE challenge
 *   oauth2_authorization_consent  what a user agreed to share with a client (unused today: consent is off)
 * </pre>
 * Before this, all three were in memory (clients from {@code application.properties}). In memory, a restart loses
 * every authorization in progress (a code issued just before can't be redeemed after), and a second instance of
 * the server wouldn't know the codes the first one issued. In the database, both work.
 * <p>
 * Each bean replaces the in-memory default: Spring Boot creates its in-memory client repository only when no
 * {@link RegisteredClientRepository} bean exists, and the authorization server uses the
 * {@link OAuth2AuthorizationService} and {@link OAuth2AuthorizationConsentService} beans when present.
 * <p>
 * Expired rows are not deleted automatically: the README has the clean-up SQL.
 */
@Configuration
public class ClientsConfig {

	@Bean
	RegisteredClientRepository registeredClientRepository(JdbcTemplate jdbc) {
		return new JdbcRegisteredClientRepository(jdbc);
	}

	@Bean
	OAuth2AuthorizationService authorizationService(JdbcTemplate jdbc, RegisteredClientRepository clients) {
		return new JdbcOAuth2AuthorizationService(jdbc, clients);
	}

	@Bean
	OAuth2AuthorizationConsentService authorizationConsentService(JdbcTemplate jdbc,
			RegisteredClientRepository clients) {
		return new JdbcOAuth2AuthorizationConsentService(jdbc, clients);
	}
}
