package io.github.debajdutta.authserver;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import io.github.debajdutta.authserver.security.DemoUserSeeder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/**
 * Users in the auth-server's own database (Spring Security's standard {@code users} / {@code authorities} tables;
 * H2 in tests, MySQL {@code auth_db} when running): seeded once, stored as hashes, and the tables are the source of
 * truth: disabling a user or changing a role in SQL applies at the next sign-in.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class UsersDatabaseTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DemoUserSeeder seeder;

	@AfterEach
	void restoreDemoUsers() {
		// The database is shared by all tests in this context: undo what a test changed
		jdbc.update("UPDATE users SET enabled = TRUE WHERE username = 'noah'");
		jdbc.update("UPDATE authorities SET authority = 'ROLE_READER' WHERE username = 'paige'");
	}

	@Test
	void demoUsersAreInTheDatabaseWithTheirRoles() {
		List<String> roles = jdbc.queryForList(
				"SELECT CONCAT(username, '=', authority) FROM authorities ORDER BY username", String.class);
		assertThat(roles).containsExactly("ada=ROLE_ADMIN", "paige=ROLE_READER", "penn=ROLE_WRITER");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(4);
	}

	@Test
	void passwordsAreStoredAsHashesOnly() {
		List<String> passwords = jdbc.queryForList("SELECT password FROM users", String.class);
		assertThat(passwords).hasSize(4).allSatisfy(stored -> assertThat(stored).startsWith("{bcrypt}$2a$"));
		assertThat(passwords).doesNotContain("password");
	}

	@Test
	void seedingAgainCreatesNothingAndChangesNothing(CapturedOutput output) {
		jdbc.update("UPDATE authorities SET authority = 'ROLE_WRITER' WHERE username = 'paige'");

		assertThat(seeder.seed()).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(4);
		assertThat(jdbc.queryForObject("SELECT authority FROM authorities WHERE username = 'paige'", String.class))
				.isEqualTo("ROLE_WRITER");   // existing users are left as they are
		assertThat(output).contains("Users: 4 in database (created 0)").doesNotContain("{bcrypt}");
	}

	@Test
	void disabledUserCannotSignIn() throws Exception {
		jdbc.update("UPDATE users SET enabled = FALSE WHERE username = 'noah'");

		mvc.perform(formLogin().user("noah").password("password"))
				.andExpect(unauthenticated())
				.andExpect(redirectedUrl("/login?error"));
	}

	@Test
	void roleChangedInTheDatabaseAppliesAtTheNextSignIn() throws Exception {
		jdbc.update("UPDATE authorities SET authority = 'ROLE_WRITER' WHERE username = 'paige'");

		mvc.perform(formLogin().user("paige").password("password"))
				.andExpect(authenticated().withUsername("paige").withRoles("WRITER"));
	}
}
