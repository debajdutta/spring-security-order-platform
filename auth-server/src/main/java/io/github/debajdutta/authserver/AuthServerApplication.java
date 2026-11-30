package io.github.debajdutta.authserver;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Our own OAuth2 / OpenID Connect authorization server: users log in here and receive
 * signed JWT access tokens, which order-service validates. A separate service from
 * order-service, with its own port (9000), build and (later) database.
 */
@SpringBootApplication
public class AuthServerApplication {

	public static void main(String[] args) {
		SpringApplication.run(AuthServerApplication.class, args);
	}
}
