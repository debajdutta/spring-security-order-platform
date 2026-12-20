package io.github.debajdutta.orderservice.inventory;

/**
 * "Is this product in stock?", asked before an order is created (phase 7). The real implementation calls
 * inventory-service with order-service's own token ({@link InventoryStockCheck}); tests replace it with a fake.
 * <p>
 * Outcomes, as the order API answers them:
 * <pre>
 *   enough stock                        returns normally                        -&gt; the order is created (201)
 *   not enough, or unknown product      BusinessRuleException                   -&gt; 409
 *   inventory or auth-server unusable   {@link StockCheckUnavailableException}   -&gt; 503, no order (fail closed)
 * </pre>
 */
public interface StockCheck {

    /** Returns if {@code quantity} units of {@code product} are in stock; throws otherwise (see above). */
    void requireInStock(String product, int quantity);
}
