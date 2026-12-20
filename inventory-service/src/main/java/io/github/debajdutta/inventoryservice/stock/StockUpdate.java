package io.github.debajdutta.inventoryservice.stock;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /api/v1/stock}: set a product's stock to a new quantity (needs scope {@code inventory.write} and
 * role ADMIN; no client has that in phase 7, so in the demo stock is changed with SQL).
 */
public record StockUpdate(
		@NotBlank @Size(max = 100) String product,
		@NotNull @Min(0) @Max(1_000_000) Integer quantity) {
}
