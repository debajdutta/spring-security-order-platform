package io.github.debajdutta.orderservice.inventory;

/**
 * Stock couldn't be checked: inventory-service or the auth-server is down, slow, failing, or refuses order-service's
 * token. The order is not created (fail closed): answered 503 with Retry-After (GlobalExceptionHandler).
 */
public class StockCheckUnavailableException extends RuntimeException {

    public StockCheckUnavailableException(Throwable cause) {
        super("Stock can't be checked right now. Please try again in a moment.", cause);
    }
}
