package io.github.debajdutta.inventoryservice.stock;

/** No stock row for this product: answered 404 (see {@link StockExceptionHandler}). */
public class ProductNotFoundException extends RuntimeException {

	public ProductNotFoundException() {
		super("This product is not in the inventory");
	}
}
