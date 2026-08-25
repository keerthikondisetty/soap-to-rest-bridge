package com.keerthi.bridge.client;

/**
 * Separate from unavailable, because the two mean different things to whoever
 * is on call. Unreachable is usually the vendor being down; timing out under
 * load is usually the vendor being overloaded, and the second one gets worse
 * if you retry hard.
 */
public class InventoryTimeoutException extends RuntimeException {

    public InventoryTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
