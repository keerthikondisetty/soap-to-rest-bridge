package com.keerthi.bridge;

import com.keerthi.bridge.legacy.InventoryEndpoint;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.ws.client.core.WebServiceTemplate;

/**
 * Runs the whole thing on a random port and points the client at itself.
 *
 * There is no mocked WebServiceTemplate here on purpose. A mock would return
 * whatever exception I told it to, which proves the mapping code compiles and
 * nothing else. Everything worth testing in an integration lives between the
 * two sides: whether a fault really arrives as HTTP 500, whether a read
 * timeout really surfaces as a SocketTimeoutException, whether the schema
 * really rejects a bad sku. A mock answers all three by assumption.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        // Has to resolve at startup, and the real port is not known that
        // early. The @BeforeEach below points the template at the port the
        // server actually got.
        properties = "inventory.url=http://localhost:0/ws")
public abstract class BridgeTestBase {

    @LocalServerPort
    protected int port;

    @Autowired
    protected TestRestTemplate rest;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @Autowired
    private WebServiceTemplate template;

    @BeforeEach
    void resetState() {
        // A DynamicPropertySource cannot do this: the property is read while
        // the context is building and local.server.port does not exist yet.
        template.setDefaultUri("http://localhost:" + port + "/ws");

        InventoryEndpoint.resetCalls();
        // Otherwise a test that deliberately trips the breaker leaves it open
        // and the next test fails for a reason that has nothing to do with it.
        breakers.getAllCircuitBreakers().forEach(b -> b.reset());
    }

    protected String url(String path) {
        return "http://localhost:" + port + path;
    }
}
