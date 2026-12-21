package io.github.debajdutta.orderservice.inventory;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.debajdutta.orderservice.common.exception.BusinessRuleException;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Test-only stand-in for inventory-service: every {@code @SpringBootTest} context picks it up (it is in the
 * application's package, under src/test) and prefers it ({@code @Primary}) over {@link InventoryStockCheck}, so tests
 * that create orders don't need a running inventory-service. "In stock" by default.
 * <p>
 * This is why production code has no switch to turn the stock check off: a flag that disables a check is exactly what
 * shouldn't exist in production. Tests that need another outcome set {@link #mode} and call {@link #reset()} after.
 */
@Component
@Primary
public class FakeStockCheck implements StockCheck {

    public enum Mode { IN_STOCK, NOT_ENOUGH, UNAVAILABLE }

    private volatile Mode mode = Mode.IN_STOCK;
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public void requireInStock(String product, int quantity) {
        calls.incrementAndGet();
        switch (mode) {
            case IN_STOCK -> { }
            case NOT_ENOUGH -> throw new BusinessRuleException(InventoryStockCheck.NOT_ENOUGH);
            case UNAVAILABLE -> throw new StockCheckUnavailableException(new RuntimeException("inventory-service is down (test)"));
        }
    }

    public void mode(Mode mode) {
        this.mode = mode;
    }

    public int calls() {
        return calls.get();
    }

    public void reset() {
        mode = Mode.IN_STOCK;
        calls.set(0);
    }
}
