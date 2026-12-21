package io.github.debajdutta.inventoryservice.stock;

import io.github.debajdutta.inventoryservice.security.LogSafe;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock levels. Who may call what is decided in security/SecurityConfig, before a request gets here:
 * <pre>
 *   GET /api/v1/stock?product=Wireless Mouse   scope inventory.read                (order-service's token has it)
 *   PUT /api/v1/stock {product, quantity}      scope inventory.write + role ADMIN  (no client has it: 403)
 * </pre>
 * Logging: the product is catalog data (not personal), so it may be logged; it comes from the caller, so through
 * {@link LogSafe}. Who asked is the token's subject ({@code order-service}). The access log line of the same request
 * shows the path and the client, without the query string.
 * <p>
 * Input checks ({@code @NotBlank}, {@code @Size}, {@code @Valid}) use Spring MVC's built-in method validation: a bad
 * value answers 400 as Problem Details. (No class-level {@code @Validated}: that would switch to proxy-based validation,
 * whose exception isn't mapped to 400.)
 */
@RestController
@RequestMapping("/api/v1/stock")
class StockController {

	private static final Logger log = LoggerFactory.getLogger(StockController.class);

	private final StockRepository stock;

	StockController(StockRepository stock) {
		this.stock = stock;
	}

	/** 200 with the level; 404 when the product is unknown; 400 without {@code product}. */
	@GetMapping
	StockLevel get(@RequestParam @NotBlank @Size(max = 100) String product, Authentication caller) {
		StockLevel level = stock.find(product).orElseThrow(ProductNotFoundException::new);
		log.debug("Stock of {} looked up by {}: {}", LogSafe.value(level.product()), LogSafe.value(caller.getName()),
				level.quantity());
		return level;
	}

	/** Sets a product's stock (an existing product only: 404 otherwise). Recorded with who did it ({@code updated_by}). */
	@PutMapping
	StockLevel set(@Valid @RequestBody StockUpdate update, Authentication caller) {
		if (!stock.updateQuantity(update.product(), update.quantity(), caller.getName())) {
			throw new ProductNotFoundException();
		}
		StockLevel level = stock.find(update.product()).orElseThrow(ProductNotFoundException::new);
		log.info("Stock of {} set to {} by {}", LogSafe.value(level.product()), level.quantity(),
				LogSafe.value(caller.getName()));
		return level;
	}
}
