package io.github.debajdutta.inventoryservice.stock;

/**
 * How many of a product are in stock: the response of {@code GET /api/v1/stock?product=...}.
 *
 * @param product  the product's name as stored (e.g. {@code Wireless Mouse}, whatever case the caller used)
 * @param quantity units in stock, never negative
 */
public record StockLevel(String product, int quantity) {
}
