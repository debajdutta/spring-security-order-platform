package io.github.debajdutta.inventoryservice.stock;

import java.util.Locale;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The {@code stock} table (schema.sql), with plain SQL through {@link JdbcClient}. Every value is a bound parameter
 * ({@code :name}), never concatenated into the SQL, so a product name can't inject SQL.
 * <p>
 * Products are looked up case-insensitively: {@code product_key} is the name trimmed and lower-cased, so
 * "wireless mouse" finds "Wireless Mouse".
 */
@Repository
class StockRepository {

	private final JdbcClient jdbc;

	StockRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	Optional<StockLevel> find(String product) {
		return jdbc.sql("SELECT product, quantity FROM stock WHERE product_key = :key")
				.param("key", key(product))
				.query((rs, row) -> new StockLevel(rs.getString("product"), rs.getInt("quantity")))
				.optional();
	}

	/** Sets the quantity; returns false when the product doesn't exist (nothing changed). */
	boolean updateQuantity(String product, int quantity, String updatedBy) {
		int rows = jdbc.sql("UPDATE stock SET quantity = :quantity, updated_at = CURRENT_TIMESTAMP, updated_by = :by "
						+ "WHERE product_key = :key")
				.param("quantity", quantity)
				.param("by", updatedBy)
				.param("key", key(product))
				.update();
		return rows == 1;
	}

	boolean exists(String product) {
		return find(product).isPresent();
	}

	void insert(String product, int quantity, String createdBy) {
		jdbc.sql("INSERT INTO stock (product_key, product, quantity, updated_at, updated_by) "
						+ "VALUES (:key, :product, :quantity, CURRENT_TIMESTAMP, :by)")
				.param("key", key(product))
				.param("product", product.trim())
				.param("quantity", quantity)
				.param("by", createdBy)
				.update();
	}

	int count() {
		return jdbc.sql("SELECT COUNT(*) FROM stock").query(Integer.class).single();
	}

	static String key(String product) {
		return product.trim().toLowerCase(Locale.ROOT);
	}
}
