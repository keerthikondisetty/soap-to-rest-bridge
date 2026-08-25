package com.keerthi.bridge.client;

/** The vendor is unreachable, slow, or broken. Retryable. */
public class InventoryUnavailableException extends RuntimeException {

    public InventoryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
