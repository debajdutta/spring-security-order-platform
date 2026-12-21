package io.github.debajdutta.gateway.bff;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.client.endpoint.AbstractOAuth2AuthorizationGrantRequest;
import org.springframework.security.oauth2.client.endpoint.NimbusJwtClientAuthenticationParametersConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.client.endpoint.ReactiveOAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.WebClientReactiveAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.WebClientReactiveRefreshTokenTokenResponseClient;

/**
 * How the gateway authenticates itself at Entra's token endpoint: a client assertion (RFC 7523, OIDC Core 9
 * {@code private_key_jwt}) signed with {@link GatewayIdentity}'s key, for both token requests it makes: exchanging the
 * sign-in code and refreshing the access token later. No client secret exists for the gateway.
 * <p>
 * The assertion's claims are Spring Security's: {@code iss} = {@code sub} = the client ID, {@code aud} = the token
 * endpoint, a random {@code jti}, valid 60 seconds. Spring Security's {@code oauth2Login()} and its authorized-client
 * manager (used by the token relay) pick these two beans up by type.
 */
@Configuration(proxyBeanMethods = false)
@Profile("entra")
class ClientAssertionConfig {

	private static final Logger log = LoggerFactory.getLogger(ClientAssertionConfig.class);

	@Bean
	GatewayIdentity gatewayIdentity(SslBundles bundles) {
		GatewayIdentity identity = GatewayIdentity.from(bundles.getBundle(GatewayIdentity.BUNDLE));
		log.info("Signing in to Entra with certificate {} (x5t#S256={}), valid until {}",
				identity.certificate().getSubjectX500Principal().getName(),
				identity.signingKey().getX509CertSHA256Thumbprint(), identity.certificate().getNotAfter().toInstant());
		return identity;
	}

	@Bean
	ReactiveOAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> authorizationCodeTokenResponseClient(
			GatewayIdentity identity) {
		WebClientReactiveAuthorizationCodeTokenResponseClient client = new WebClientReactiveAuthorizationCodeTokenResponseClient();
		client.addParametersConverter(clientAssertion(identity));
		return client;
	}

	@Bean
	ReactiveOAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> refreshTokenTokenResponseClient(
			GatewayIdentity identity) {
		WebClientReactiveRefreshTokenTokenResponseClient client = new WebClientReactiveRefreshTokenTokenResponseClient();
		client.addParametersConverter(clientAssertion(identity));
		// One line per renewal, without the tokens (a failed renewal is logged by edge/UpstreamErrorHandler)
		return grant -> client.getTokenResponse(grant).doOnNext(response -> log.info("Access token refreshed: client={}",
				grant.getClientRegistration().getRegistrationId()));
	}

	private static <T extends AbstractOAuth2AuthorizationGrantRequest> NimbusJwtClientAuthenticationParametersConverter<T> clientAssertion(
			GatewayIdentity identity) {
		NimbusJwtClientAuthenticationParametersConverter<T> converter = new NimbusJwtClientAuthenticationParametersConverter<>(
				registration -> identity.signingKey());
		// x5t#S256 comes from the key; add the SHA-1 form too (GatewayIdentity says why)
		converter.setJwtClientAssertionCustomizer(context -> context.getHeaders().x509SHA1Thumbprint(identity.sha1Thumbprint()));
		return converter;
	}
}
