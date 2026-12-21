package io.github.debajdutta.inventoryservice.stock;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the demo stock at startup, <b>only for products that are missing</b> (like the auth-server's demo users and
 * clients): existing rows, and quantities changed later, are kept, so the table is the source of truth.
 * <p>
 * The products are the ones in order-service's sample orders. Two are sold out (0), so creating an order for them
 * shows the 409 path: "27-inch Monitor" and "Standing Desk". Logs the count only:
 * {@code Stock: 15 products in database (created 15)}.
 */
@Component
class StockSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(StockSeeder.class);

	static final Map<String, Integer> DEMO_STOCK = demoStock();

	private final StockRepository stock;
	private final boolean enabled;

	StockSeeder(StockRepository stock, @Value("${app.seed-stock:true}") boolean enabled) {
		this.stock = stock;
		this.enabled = enabled;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (enabled) {
			seed();
		}
	}

	/** Adds the missing demo products; returns how many were created. Public for tests. */
	public int seed() {
		int created = 0;
		for (Map.Entry<String, Integer> product : DEMO_STOCK.entrySet()) {
			if (!stock.exists(product.getKey())) {
				stock.insert(product.getKey(), product.getValue(), "seed");
				created++;
			}
		}
		log.info("Stock: {} products in database (created {})", stock.count(), created);
		return created;
	}

	private static Map<String, Integer> demoStock() {
		Map<String, Integer> demo = new LinkedHashMap<>();
		demo.put("Laptop Stand", 40);
		demo.put("Mechanical Keyboard", 25);
		demo.put("USB-C Hub", 60);
		demo.put("27-inch Monitor", 0);          // sold out: an order for it gets 409
		demo.put("Wireless Mouse", 120);
		demo.put("Noise Cancelling Headphones", 15);
		demo.put("Webcam 1080p", 30);
		demo.put("Desk Lamp", 50);
		demo.put("Ergonomic Chair", 8);
		demo.put("Standing Desk", 0);            // sold out
		demo.put("Laptop Sleeve 15%", 70);
		demo.put("HDMI Cable 2m", 200);
		demo.put("Portable SSD 1TB", 35);
		demo.put("Docking Station", 12);
		demo.put("Mouse Pad XL", 90);
		return Collections.unmodifiableMap(demo);   // keeps the order above
	}
}
