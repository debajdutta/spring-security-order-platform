package io.github.debajdutta.orderservice.inventory;

/** inventory-service's answer to {@code GET /api/v1/stock?product=...}. */
record StockLevel(String product, int quantity) {
}
