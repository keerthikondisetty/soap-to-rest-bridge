package com.keerthi.bridge.legacy;

import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;

/**
 * A system fault: the vendor is broken, not the request.
 *
 * SERVER (Receiver in SOAP 1.2) is the code that means "this might work if you
 * try again". Both faults arrive as HTTP 500 with a fault body, so the code is
 * the only thing that separates them.
 */
@SoapFault(faultCode = FaultCode.SERVER, faultStringOrReason = "INVENTORY_UNAVAILABLE")
public class InventorySystemException extends RuntimeException {

    public InventorySystemException(String message) {
        super(message);
    }
}
