package io.github.debajdutta.gateway.bff;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Plays Microsoft Entra ID for the sign-in tests, at the same paths as Entra: the discovery document, the token
 * endpoint (records every request, answers with distinctive token values) and the signing keys (JWKS). The authorize
 * endpoint isn't needed: the test reads the gateway's redirect and plays the browser coming back.
 */
final class StubEntra {

	static final String CLIENT_ID = "gateway-client-id";

	static final String USER_OID = "oid-penn-0001";

	private final HttpServer server;

	private final RSAKey signingKey;

	private final List<Map<String, String>> tokenRequests = new CopyOnWriteArrayList<>();

	private final AtomicInteger userInfoCalls = new AtomicInteger();

	private final AtomicInteger issued = new AtomicInteger();

	volatile String nonce;

	volatile boolean forgeNonce;

	volatile long accessTokenSeconds = 3600;

	volatile boolean refuseRefresh;

	private StubEntra() {
		try {
			signingKey = new RSAKeyGenerator(2048).keyID("stub-entra-key").generate();
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
		server.createContext("/tenant/v2.0/.well-known/openid-configuration", exchange -> json(exchange, 200, """
				{"issuer":"%1$s","authorization_endpoint":"%2$s/tenant/oauth2/v2.0/authorize",
				 "token_endpoint":"%3$s","jwks_uri":"%2$s/tenant/discovery/v2.0/keys",
				 "userinfo_endpoint":"%2$s/oidc/userinfo","end_session_endpoint":"%2$s/tenant/oauth2/v2.0/logout",
				 "response_types_supported":["code"],"subject_types_supported":["pairwise"],
				 "id_token_signing_alg_values_supported":["RS256"],
				 "token_endpoint_auth_methods_supported":["client_secret_post","private_key_jwt","client_secret_basic"],
				 "scopes_supported":["openid","profile","email","offline_access"]}
				""".formatted(issuer(), base(), tokenEndpoint())));
		server.createContext("/tenant/discovery/v2.0/keys",
				exchange -> json(exchange, 200, new JWKSet(signingKey.toPublicJWK()).toString()));
		server.createContext("/oidc/userinfo", exchange -> {
			userInfoCalls.incrementAndGet();
			json(exchange, 401, "{\"error\":\"invalid_token\"}");
		});
		server.createContext("/tenant/oauth2/v2.0/token", this::token);
		server.start();
	}

	static StubEntra start() {
		return new StubEntra();
	}

	private void token(HttpExchange exchange) throws IOException {
		Map<String, String> form = form(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		tokenRequests.add(form);
		String grant = form.get("grant_type");
		if ("refresh_token".equals(grant) && refuseRefresh) {
			json(exchange, 400, "{\"error\":\"invalid_grant\",\"error_description\":\"AADSTS700082: expired\"}");
			return;
		}
		int n = issued.incrementAndGet();
		StringBuilder body = new StringBuilder()
				.append("{\"token_type\":\"Bearer\",\"expires_in\":").append(accessTokenSeconds)
				.append(",\"access_token\":\"").append(accessToken(n)).append('"')
				.append(",\"refresh_token\":\"").append(refreshToken(n)).append('"')
				.append(",\"scope\":\"api://order-service-api/Orders.Read api://order-service-api/Orders.Write\"");
		if ("authorization_code".equals(grant)) {
			body.append(",\"id_token\":\"").append(idToken()).append('"');
		}
		json(exchange, 200, body.append('}').toString());
	}

	private String idToken() {
		Instant now = Instant.now();
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.issuer(issuer())
				.subject("pairwise-sub-of-penn")
				.audience(CLIENT_ID)
				.issueTime(Date.from(now))
				.expirationTime(Date.from(now.plusSeconds(3600)))
				.claim("nonce", forgeNonce ? "not-the-nonce-the-gateway-sent" : nonce)
				.claim("oid", USER_OID)
				.claim("name", "Penn Example")
				.claim("preferred_username", "penn@example.test")
				.build();
		try {
			SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(),
					claims);
			jwt.sign(new RSASSASigner(signingKey));
			return jwt.serialize();
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Distinctive, so the tests can check they never show up in a log. */
	static String accessToken(int n) {
		return "stub-access-token-" + n;
	}

	static String refreshToken(int n) {
		return "stub-refresh-token-" + n;
	}

	private static Map<String, String> form(String body) {
		Map<String, String> values = new LinkedHashMap<>();
		for (String pair : body.split("&")) {
			if (!pair.isEmpty()) {
				int eq = pair.indexOf('=');
				String name = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
				String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
				values.put(name, value);
			}
		}
		return values;
	}

	private static void json(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}

	private String base() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	String issuer() {
		return base() + "/tenant/v2.0";
	}

	String tokenEndpoint() {
		return base() + "/tenant/oauth2/v2.0/token";
	}

	List<Map<String, String>> tokenRequests() {
		return tokenRequests;
	}

	Map<String, String> lastTokenRequest() {
		return tokenRequests.isEmpty() ? null : tokenRequests.get(tokenRequests.size() - 1);
	}

	int userInfoCalls() {
		return userInfoCalls.get();
	}

	/** Back to the defaults between tests (the gateway and this stub are shared by all tests of a class). */
	void reset() {
		tokenRequests.clear();
		nonce = null;
		forgeNonce = false;
		accessTokenSeconds = 3600;
		refuseRefresh = false;
	}

	/** The access token of the last successful token answer. */
	String lastAccessToken() {
		return accessToken(issued.get());
	}

	String lastRefreshToken() {
		return refreshToken(issued.get());
	}
}
