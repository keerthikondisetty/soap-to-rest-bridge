package com.keerthi.bridge;

import static org.assertj.core.api.Assertions.assertThat;

import com.keerthi.bridge.legacy.InventoryEndpoint;
import com.keerthi.bridge.web.ProductResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ProductBridgeTest extends BridgeTestBase {

    @Test
    void aRealSkuComesBackAsJsonWithTheVendorFieldsDropped() {
        ResponseEntity<ProductResponse> response =
                rest.getForEntity(url("/api/products/SKU-1001"), ProductResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().sku()).isEqualTo("SKU-1001");
        assertThat(response.getBody().name()).isEqualTo("Cast iron skillet");
        assertThat(response.getBody().inStock()).isTrue();

        // warehouse is an internal detail of theirs and is not in the record,
        // so it cannot leak into this API by accident later.
        assertThat(response.getBody().toString()).doesNotContain("STL-1");
    }

    @Test
    void inStockIsDerivedHereRatherThanTakenFromTheVendor() {
        ResponseEntity<ProductResponse> response =
                rest.getForEntity(url("/api/products/SKU-1003"), ProductResponse.class);

        assertThat(response.getBody().availableQuantity()).isZero();
        assertThat(response.getBody().inStock()).isFalse();
    }

    /**
     * The mapping a naive bridge gets wrong.
     *
     * The fault arrives as HTTP 500 with a fault body, exactly like a vendor
     * outage does. Reading the status code alone turns "that product does not
     * exist" into "the integration is down".
     */
    @Test
    void anUnknownSkuIs404AndIsNotRetried() {
        ResponseEntity<String> response =
                rest.getForEntity(url("/api/products/SKU-9999"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).contains("Product not found");

        // The important half. Retrying a business answer is three calls to be
        // told the same no, and during an incident it triples the load on a
        // system that is already in trouble.
        assertThat(InventoryEndpoint.callsFor("SKU-9999")).isEqualTo(1);
    }

    @Test
    void aVendorFailureIs502AndIsRetried() {
        ResponseEntity<String> response =
                rest.getForEntity(url("/api/products/SKU-BOOM"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(response.getBody()).contains("Inventory unavailable");
        assertThat(InventoryEndpoint.callsFor("SKU-BOOM")).isEqualTo(3);
    }

    /**
     * The vendor takes 8 seconds. The read timeout is 3.
     *
     * Without a timeout this request never returns and the thread serving it
     * is gone. That is the failure that takes a service down because of an
     * outage in someone else's, and it does not show up in testing, where a
     * broken vendor refuses the connection quickly.
     */
    @Test
    void aVendorThatStopsAnsweringIs504RatherThanAHungThread() {
        long started = System.currentTimeMillis();

        ResponseEntity<String> response =
                rest.getForEntity(url("/api/products/SKU-SLOW"), String.class);

        long elapsed = System.currentTimeMillis() - started;

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
        assertThat(response.getBody()).contains("Inventory timed out");

        // Three attempts of a 3 second timeout plus backoff, and comfortably
        // less than one 8 second call would have taken.
        assertThat(elapsed).isLessThan(15_000);
    }

    /**
     * The schema is enforced, not decorative.
     *
     * "lower-case" does not match the declared sku pattern, so the XML layer
     * rejects it as a client fault before any endpoint code runs, and the
     * bridge turns that into a 400 rather than blaming the vendor with a 500.
     */
    @Test
    void aSkuTheContractDoesNotAllowIs400() {
        ResponseEntity<String> response =
                rest.getForEntity(url("/api/products/lower-case"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).contains("Invalid request");
    }
}
