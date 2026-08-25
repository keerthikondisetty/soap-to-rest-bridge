package com.keerthi.bridge.web;

import com.keerthi.bridge.client.InventoryTimeoutException;
import com.keerthi.bridge.client.InventoryUnavailableException;
import com.keerthi.bridge.client.ProductNotFoundException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Four vendor failures, four different status codes.
 *
 * A bridge that returns 500 for everything is the common version and it is
 * actively harmful: the caller cannot tell "this will never work" from "try
 * again in a minute", so it either retries forever or gives up on a request
 * that would have succeeded.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ProductNotFoundException.class)
    public ProblemDetail notFound(ProductNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Product not found", e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail rejected(IllegalArgumentException e) {
        // The vendor said the request was wrong. Passing that back as a 500
        // would blame the integration for the caller's mistake.
        return problem(HttpStatus.BAD_REQUEST, "Invalid request", e.getMessage());
    }

    /**
     * 504, not 502. The distinction survives all the way to the dashboard, and
     * a spike of one means something different from a spike of the other.
     */
    @ExceptionHandler(InventoryTimeoutException.class)
    public ProblemDetail timedOut(InventoryTimeoutException e) {
        return problem(HttpStatus.GATEWAY_TIMEOUT, "Inventory timed out",
                "The inventory system did not answer in time.");
    }

    @ExceptionHandler(InventoryUnavailableException.class)
    public ProblemDetail unavailable(InventoryUnavailableException e) {
        return problem(HttpStatus.BAD_GATEWAY, "Inventory unavailable",
                "The inventory system could not be reached.");
    }

    /**
     * The breaker is open, so this call was never attempted.
     *
     * 503 with Retry-After is the honest answer: it says the failure is ours
     * to recover from and gives the caller a number instead of a guess.
     */
    @ExceptionHandler(CallNotPermittedException.class)
    public ProblemDetail breakerOpen(CallNotPermittedException e) {
        ProblemDetail problem = problem(HttpStatus.SERVICE_UNAVAILABLE,
                "Inventory calls suspended",
                "Too many recent failures talking to the inventory system. "
                        + "Calls are paused so it can recover.");
        problem.setProperty("retryAfterSeconds", 10);
        return problem;
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(title);
        problem.setDetail(detail);
        return problem;
    }
}
