package io.github.debajdutta.authserver.security;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.stereotype.Component;

/**
 * Registers the demo client applications at startup, <b>only those that are missing</b>:
 * <pre>
 *   postman      public client (no secret), Authorization Code + PKCE, for a person signing in from Postman
 *   order-batch    confidential client (secret, HTTP Basic), Client Credentials, for a backend job: orders.read only
 *   order-service  confidential client (secret, HTTP Basic), Client Credentials: order-service calling
 *                  inventory-service as itself (phase 7), inventory.read only
 * </pre>
 * Same settings as before, when they were properties in {@code application.properties}. Existing clients are never
 * changed, so the {@code oauth2_registered_client} table is the source of truth (like {@link DemoUserSeeder} for
 * users). A deleted demo client comes back on the next start.
 * <p>
 * The order-batch secret is {@code app.security.demo-client-secret} (default {@code batch-secret}), the order-service
 * secret {@code app.security.order-service-client-secret} (default {@code order-service-secret}); both are stored as
 * BCrypt hashes with their algorithm prefix, like a user password. Logs the number of clients, never secrets or hashes:
 * {@code Clients: 3 in database (created 3)}.
 */
@Component
public class DemoClientSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoClientSeeder.class);

	static final String POSTMAN = "postman";
	static final String ORDER_BATCH = "order-batch";
	static final String ORDER_SERVICE = "order-service";

	private final RegisteredClientRepository clients;
	private final JdbcTemplate jdbc;
	private final PasswordEncoder encoder;
	private final String demoClientSecret;
	private final String orderServiceClientSecret;

	DemoClientSeeder(RegisteredClientRepository clients, JdbcTemplate jdbc, PasswordEncoder encoder,
			@Value("${app.security.demo-client-secret}") String demoClientSecret,
			@Value("${app.security.order-service-client-secret}") String orderServiceClientSecret) {
		this.clients = clients;
		this.jdbc = jdbc;
		this.encoder = encoder;
		this.demoClientSecret = demoClientSecret;
		this.orderServiceClientSecret = orderServiceClientSecret;
	}

	@Override
	public void run(ApplicationArguments args) {
		seed();
	}

	/** Registers the missing demo clients; returns how many were created. Public for tests. */
	public int seed() {
		int created = 0;
		if (clients.findByClientId(POSTMAN) == null) {
			clients.save(postman());
			created++;
		}
		if (clients.findByClientId(ORDER_BATCH) == null) {
			clients.save(orderBatch());   // hashes the secret only when it is needed
			created++;
		}
		if (clients.findByClientId(ORDER_SERVICE) == null) {
			clients.save(orderService());
			created++;
		}
		Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM oauth2_registered_client", Integer.class);
		log.info("Clients: {} in database (created {})", total, created);
		return created;
	}

	/**
	 * The Postman app, used by a person to get tokens. Public client (no secret: a desktop app can't keep one), so it
	 * must use PKCE. Authorization Code flow: the user signs in here in a browser, Postman receives a code at its
	 * callback URL and exchanges it (with the PKCE verifier) for tokens.
	 * <p>
	 * refresh_token is listed, but the authorization server issues refresh tokens only to clients that authenticate
	 * (with a secret, key or certificate). A public client gets an access token and an ID token; when the access token
	 * expires it simply runs the flow again (the login session skips the form).
	 */
	private static RegisteredClient postman() {
		return RegisteredClient.withId(UUID.randomUUID().toString())
				.clientId(POSTMAN)
				.clientName("Postman (desktop app, public client)")
				.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
				.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
				.authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
				.redirectUri("https://oauth.pstmn.io/v1/callback")
				.scope(OidcScopes.OPENID)
				.scope(OidcScopes.PROFILE)
				.scope("orders.read")
				.scope("orders.write")
				.clientSettings(ClientSettings.builder()
						.requireProofKey(true)
						.requireAuthorizationConsent(false)
						.build())
				.build();
	}

	/**
	 * A backend job (no user involved), e.g. a nightly report. Confidential client: it authenticates itself at the
	 * token endpoint with its id and secret (HTTP Basic, client_secret_basic). Client Credentials flow: one POST to
	 * /oauth2/token, no browser. The token represents the client itself (sub = order-batch). May only ask for
	 * orders.read: any other scope is rejected with invalid_scope.
	 */
	private RegisteredClient orderBatch() {
		return RegisteredClient.withId(UUID.randomUUID().toString())
				.clientId(ORDER_BATCH)
				.clientName("Order batch job (confidential client)")
				.clientSecret(encoder.encode(demoClientSecret))
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
				.scope("orders.read")
				.build();
	}

	/**
	 * order-service acting as itself, not for a user (phase 7): it asks inventory-service whether a product is in
	 * stock before creating an order. Confidential client with a secret (HTTP Basic), Client Credentials flow.
	 * Least privilege: only {@code inventory.read}, so it can look stock up but not change it (PUT /stock needs
	 * {@code inventory.write}, which no client has). Its tokens get {@code aud = ["inventory-service"]} from the scope
	 * (see {@link ScopeAudiencesProperties}), so they are useless at order-service and anywhere else.
	 */
	private RegisteredClient orderService() {
		return RegisteredClient.withId(UUID.randomUUID().toString())
				.clientId(ORDER_SERVICE)
				.clientName("order-service calling inventory-service (confidential client)")
				.clientSecret(encoder.encode(orderServiceClientSecret))
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
				.scope("inventory.read")
				.build();
	}
}
