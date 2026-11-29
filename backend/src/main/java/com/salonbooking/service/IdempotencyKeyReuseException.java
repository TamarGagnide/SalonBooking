package com.salonbooking.service;

/** The same Idempotency-Key was sent with a different booking request. */
public class IdempotencyKeyReuseException extends RuntimeException {
    public IdempotencyKeyReuseException(String message) {
        super(message);
    }
}
