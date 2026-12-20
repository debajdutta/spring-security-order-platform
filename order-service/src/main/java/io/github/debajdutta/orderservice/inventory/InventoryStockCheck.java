package io.github.debajdutta.orderservice.inventory;

import javax.net.ssl.SSLException;

import io.github.debajdutta.orderservice.common.exception.BusinessRuleException;
import io.github.debajdutta.orderservice.security.LogSafe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks inventory-service ({@code GET /api/v1/stock?product=...}) with order-service's own token
 * ({@link InventoryClientConfig}), and turns every outcome into one of three:
 * <pre>
 *   200, quantity &gt;= requested       in stock: return                                    INFO  "available"
 *   200, quantity &lt;  requested       409 "Not enough stock for this product"             INFO  "not enough"
 *   404 (unknown product)            409, same message                                   INFO  "not enough"
 *   connection refused, timeout, 5xx 503 (StockCheckUnavailableException), no order       WARN  with the cause
 *   TLS handshake failed             503                                                 WARN  "TLS handshake failed": a
 *                                                                                              certificate or trust problem
 *   token refused by the auth-server 503                                                 WARN  with the OAuth2 error code
 *   401 / 403 from inventory-service 503: order-service's token or rights are wrong        ERROR (a configuration problem)
 * </pre>
 * Fail closed: when stock can't be checked, no order is created. Failing open ("create it anyway") would let
 * orders through whenever inventory is down, exactly when nobody is watching.
 * <p>
 * Logging, identifiers only: the requested quantity, the stock level, the HTTP status or error type. Not the product
 * (order-service's rule: no order content in its logs; inventory-service logs the product it was asked about), never
 * the token or the client secret.
 */
@Component
class InventoryStockCheck implements StockCheck {

    private static final Logger log = LoggerFactory.getLogger(InventoryStockCheck.class);

    static final String NOT_ENOUGH = "Not enough stock for this product.";

    private final RestClient inventory;

    InventoryStockCheck(RestClient inventoryRestClient) {
        this.inventory = inventoryRestClient;
    }

    @Override
    public void requireInStock(String product, int quantity) {
        StockLevel level;
        try {
            level = inventory.get()
                    // A URI variable, so the value is fully encoded: "Laptop Sleeve 15%" -> ...15%25, spaces -> %20
                    .uri(uri -> uri.path("/api/v1/stock").queryParam("product", "{product}").build(product))
                    .retrieve()
                    .body(StockLevel.class);
        } catch (HttpClientErrorException.NotFound ex) {
            log.info("Stock check: unknown product (requested {}) -> 409", quantity);
            throw new BusinessRuleException(NOT_ENOUGH);
        } catch (HttpClientErrorException ex) {
            HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
            if (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
                // order-service's token was refused: wrong secret/scope/audience, or inventory's rules changed
                log.error("Stock check refused by inventory-service ({}): check order-service's client and scopes -> 503",
                        ex.getStatusCode().value());
            } else {
                log.warn("Stock check failed: inventory-service answered {} -> 503", ex.getStatusCode().value());
            }
            throw new StockCheckUnavailableException(ex);
        } catch (OAuth2AuthorizationException ex) {
            // No token: the auth-server is down or slow, or it refused the client (e.g. invalid_client)
            log.warn("Stock check failed: no token for inventory-service ({}) -> 503",
                    LogSafe.value(ex.getError().getErrorCode()));
            throw new StockCheckUnavailableException(ex);
        } catch (RestClientException ex) {
            if (causedBy(ex, SSLException.class)) {
                // Mutual TLS refused: our certificate isn't accepted, or inventory's isn't trusted (wrong CA, expired,
                // host name mismatch). Logged without certificate details; the cause is in the exception.
                log.warn("Stock check failed: TLS handshake with inventory-service failed (certificate or trust) -> 503");
                throw new StockCheckUnavailableException(ex);
            }
            // Connection refused, timeout (ResourceAccessException), 5xx, unreadable answer
            log.warn("Stock check failed: inventory-service unreachable or failing ({}) -> 503",
                    ex.getClass().getSimpleName());
            throw new StockCheckUnavailableException(ex);
        }
        if (level == null || level.quantity() < quantity) {
            log.info("Stock check: not enough (requested {}, in stock {}) -> 409", quantity,
                    level == null ? "-" : level.quantity());
            throw new BusinessRuleException(NOT_ENOUGH);
        }
        log.info("Stock check: available (requested {}, in stock {})", quantity, level.quantity());
    }

    private static boolean causedBy(Throwable ex, Class<? extends Throwable> type) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
