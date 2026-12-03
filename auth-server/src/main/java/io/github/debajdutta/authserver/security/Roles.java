package io.github.debajdutta.authserver.security;

/**
 * Role names the auth-server assigns to users (which roles a user <em>has</em>).
 * What each role may <em>do</em> is decided by the API that receives the token (order-service),
 * not here.
 * <p>
 * Spring stores a role as the authority {@code "ROLE_" + name}, e.g. {@code ROLE_READER}.
 */
public final class Roles {

	private Roles() {
	}

	/** Read and search orders. */
	public static final String READER = "READER";
	/** Create orders and change the orders they created. */
	public static final String WRITER = "WRITER";
	/** Everything, including delete and ops endpoints. */
	public static final String ADMIN = "ADMIN";
}
