package com.keerthi.bridge.legacy;

import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;

/**
 * A business fault: the request was valid, the answer is no.
 *
 * CLIENT (SOAP 1.1) or Sender (1.2) means "do not retry this, it will fail
 * the same way". That distinction is the whole reason the bridge can map this
 * to a 404 and the other one to a 502.
 */
@SoapFault(faultCode = FaultCode.CLIENT, faultStringOrReason = "PRODUCT_NOT_FOUND")
public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(String sku) {
        super("no product with sku " + sku);
    }
}
