package com.keerthi.bridge.legacy;

import com.keerthi.bridge.generated.GetProductRequest;
import com.keerthi.bridge.generated.GetProductResponse;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;

/**
 * The vendor system, standing in for somebody else's server.
 *
 * It is in this repository so the thing can be run and tested without an
 * account with a supplier. Nothing about how the bridge talks to it changes:
 * it is a real SOAP endpoint, serving a real WSDL, over real HTTP.
 *
 * Two skus behave badly on purpose, because the interesting parts of an
 * integration are the failures and a stub that always succeeds cannot
 * demonstrate any of them.
 */
@Endpoint
public class InventoryEndpoint {

    private static final Logger log = LoggerFactory.getLogger(InventoryEndpoint.class);

    private static final String NAMESPACE = "http://keerthi.com/inventory";

    /** Takes eight seconds to answer. Longer than any sane read timeout. */
    public static final String SLOW_SKU = "SKU-SLOW";

    /** Returns a SOAP fault that is not a business error. */
    public static final String BROKEN_SKU = "SKU-BOOM";

    private static final Map<String, Product> CATALOGUE = Map.of(
            "SKU-1001", new Product("Cast iron skillet", 42, 3499, "STL-1"),
            "SKU-1002", new Product("Chef knife, 8 inch", 7, 8900, "STL-1"),
            "SKU-1003", new Product("Wooden spoon", 0, 799, "KC-2"));

    private record Product(String name, int quantity, int priceCents, String warehouse) {
    }

    /**
     * How many times each sku has actually been asked for.
     *
     * The retry policy is the kind of thing everyone believes is configured
     * correctly. Counting calls on the far side is how the tests prove that a
     * business fault is not retried and a system fault is.
     */
    private static final Map<String, AtomicInteger> CALLS = new ConcurrentHashMap<>();

    public static int callsFor(String sku) {
        return CALLS.getOrDefault(sku, new AtomicInteger()).get();
    }

    public static void resetCalls() {
        CALLS.clear();
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "getProductRequest")
    @ResponsePayload
    public GetProductResponse getProduct(@RequestPayload GetProductRequest request) {
        String sku = request.getSku();
        CALLS.computeIfAbsent(sku, k -> new AtomicInteger()).incrementAndGet();
        log.info("legacy system asked for {}", sku);

        if (SLOW_SKU.equals(sku)) {
            sleep(8000);
        }
        if (BROKEN_SKU.equals(sku)) {
            throw new InventorySystemException("warehouse database is not responding");
        }

        Product product = CATALOGUE.get(sku);
        if (product == null) {
            throw new ProductNotFoundException(sku);
        }

        GetProductResponse response = new GetProductResponse();
        response.setSku(sku);
        response.setName(product.name());
        response.setAvailableQuantity(product.quantity());
        response.setPriceCents(product.priceCents());
        response.setWarehouse(product.warehouse());
        return response;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
