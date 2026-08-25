package com.keerthi.bridge;

import static org.assertj.core.api.Assertions.assertThat;

import com.keerthi.bridge.legacy.InventoryEndpoint;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * What the breaker is actually for.
 *
 * Not "fail faster", which is a side effect. The point is that a vendor
 * falling over stops receiving traffic it cannot serve, so it gets a chance to
 * recover instead of being held down by everyone retrying at once. The
 * assertion that matters is the call count on the far side, not the status
 * code on this one.
 */
class CircuitBreakerTest extends BridgeTestBase {

    @Test
    void enoughFailuresStopTheCallsFromBeingMadeAtAll() {
        // The window is 10 and each request costs 3 attempts, so four requests
        // is comfortably past the minimum with a 100% failure rate.
        for (int i = 0; i < 4; i++) {
            rest.getForEntity(url("/api/products/SKU-BOOM"), String.class);
        }

        int callsBefore = InventoryEndpoint.callsFor("SKU-BOOM");
        assertThat(callsBefore).isGreaterThanOrEqualTo(10);

        ResponseEntity<String> blocked =
                rest.getForEntity(url("/api/products/SKU-BOOM"), String.class);

        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(blocked.getBody()).contains("Inventory calls suspended");
        assertThat(blocked.getBody()).contains("retryAfterSeconds");

        // The vendor was not touched. That is the whole point.
        assertThat(InventoryEndpoint.callsFor("SKU-BOOM")).isEqualTo(callsBefore);
    }

    /**
     * An open breaker is per vendor, not per sku, so a healthy product is
     * refused too. That is correct and worth being explicit about: the breaker
     * has decided the integration is down, and it cannot know that this one
     * request would have worked.
     */
    @Test
    void anOpenBreakerRefusesHealthyRequestsToo() {
        for (int i = 0; i < 4; i++) {
            rest.getForEntity(url("/api/products/SKU-BOOM"), String.class);
        }

        ResponseEntity<String> healthy =
                rest.getForEntity(url("/api/products/SKU-1001"), String.class);

        assertThat(healthy.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(InventoryEndpoint.callsFor("SKU-1001")).isZero();
    }

    /**
     * Business answers must not count as failures.
     *
     * Without ignore-exceptions, a crawler asking for products that do not
     * exist opens the breaker and takes out the ones that do. It is a real
     * failure mode and it looks like a vendor outage in every dashboard.
     */
    @Test
    void aBurstOfNotFoundsDoesNotOpenTheBreaker() {
        for (int i = 0; i < 20; i++) {
            rest.getForEntity(url("/api/products/SKU-NOPE-" + i), String.class);
        }

        ResponseEntity<String> healthy =
                rest.getForEntity(url("/api/products/SKU-1001"), String.class);

        assertThat(healthy.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
