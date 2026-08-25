package com.keerthi.bridge.client;

import com.keerthi.bridge.generated.GetProductRequest;
import com.keerthi.bridge.generated.GetProductResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.net.SocketTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.ws.client.WebServiceIOException;
import org.springframework.ws.client.core.WebServiceTemplate;
import org.springframework.ws.soap.client.SoapFaultClientException;

/**
 * The half of the bridge that has to know SOAP exists.
 *
 * Everything above this works with plain Java types and exceptions. That is
 * the point of a bridge: the REST layer should not be catching
 * SoapFaultClientException, and nothing outside this class does.
 */
@Component
public class InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(InventoryClient.class);

    private final WebServiceTemplate template;

    public InventoryClient(WebServiceTemplate template) {
        this.template = template;
    }

    /**
     * Retry and circuit breaker, in that order of nesting.
     *
     * Retry only fires for the two exceptions that mean "the vendor is
     * broken", configured in application.yml. A retry on
     * ProductNotFoundException would be three calls to be told the same no,
     * and during an incident that triples the load on a system that is already
     * struggling.
     *
     * This is a read, so retrying is safe. The same annotation on an order
     * submission would create three orders, and the vendor's idea of
     * idempotency is the thing to check before adding it.
     */
    @CircuitBreaker(name = "inventory")
    @Retry(name = "inventory")
    public GetProductResponse getProduct(String sku) {
        GetProductRequest request = new GetProductRequest();
        request.setSku(sku);

        try {
            return (GetProductResponse) template.marshalSendAndReceive(request);

        } catch (SoapFaultClientException e) {
            throw translate(sku, e);

        } catch (WebServiceIOException e) {
            // A timeout arrives wrapped in this, so unwrapping matters. Both
            // land on HTTP 504 versus 502 downstream, and telling them apart
            // is most of the value of the alert.
            if (hasCause(e, SocketTimeoutException.class)) {
                log.warn("inventory timed out for {}", sku);
                throw new InventoryTimeoutException("inventory did not answer in time", e);
            }
            log.warn("could not reach inventory for {}: {}", sku, e.getMessage());
            throw new InventoryUnavailableException("could not reach inventory", e);
        }
    }

    /**
     * The mapping that a naive bridge gets wrong.
     *
     * Every SOAP fault arrives as HTTP 500 with a fault body, so a bridge that
     * looks at the status code alone turns "that product does not exist" into
     * "the integration is down". Callers then retry a 500 that will never
     * succeed, and the dashboard shows an outage that is not happening.
     *
     * The fault code is what separates them. CLIENT (Sender) means the request
     * was wrong and will stay wrong. SERVER (Receiver) means the far side
     * failed and it might work later.
     */
    private RuntimeException translate(String sku, SoapFaultClientException fault) {
        String reason = fault.getFaultStringOrReason();
        log.info("inventory returned a fault for {}: code={} reason={}",
                sku, fault.getFaultCode(), reason);

        if ("PRODUCT_NOT_FOUND".equals(reason)) {
            return new ProductNotFoundException(sku);
        }

        String code = fault.getFaultCode() == null ? "" : fault.getFaultCode().getLocalPart();
        if ("Client".equalsIgnoreCase(code) || "Sender".equalsIgnoreCase(code)) {
            // A client fault we do not have a case for is a bug in this
            // bridge, not a vendor outage, and it must not be retried.
            return new IllegalArgumentException("inventory rejected the request: " + reason);
        }

        return new InventoryUnavailableException("inventory fault: " + reason, fault);
    }

    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
