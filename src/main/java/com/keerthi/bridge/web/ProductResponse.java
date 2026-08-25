package com.keerthi.bridge.web;

import com.keerthi.bridge.generated.GetProductResponse;

/**
 * The REST shape, which is not the SOAP shape.
 *
 * If the generated class went straight out as JSON, the vendor's field names
 * and their next schema change would both become your public API. The
 * warehouse code is dropped here on purpose: it is an internal detail of
 * theirs and nobody calling this needs it.
 */
public record ProductResponse(String sku, String name, int availableQuantity,
                              int priceCents, boolean inStock) {

    public static ProductResponse from(GetProductResponse soap) {
        return new ProductResponse(
                soap.getSku(),
                soap.getName(),
                soap.getAvailableQuantity(),
                soap.getPriceCents(),
                soap.getAvailableQuantity() > 0);
    }
}
