-- Spring Security's standard user schema (JdbcUserDetailsManager), created only if missing.
-- Works on MySQL and on H2 (tests). Passwords are stored as hashes with an algorithm prefix: {bcrypt}$2a$10$...
CREATE TABLE IF NOT EXISTS users (
    username VARCHAR(50)  NOT NULL PRIMARY KEY,
    password VARCHAR(500) NOT NULL,
    enabled  BOOLEAN      NOT NULL
);

-- One row per user and role, e.g. (paige, ROLE_READER). A user without rows (noah) can sign in but has no role.
CREATE TABLE IF NOT EXISTS authorities (
    username  VARCHAR(50) NOT NULL,
    authority VARCHAR(50) NOT NULL,
    CONSTRAINT fk_authorities_users FOREIGN KEY (username) REFERENCES users (username),
    CONSTRAINT uk_authorities UNIQUE (username, authority)
);
