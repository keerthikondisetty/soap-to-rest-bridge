package com.keerthi.bridge.client;

/** A business answer, not a failure. Never retried. */
public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(String sku) {
        super("no product with sku " + sku);
    }
}
