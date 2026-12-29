package com.gym.backend.exception;

/**
 * The caller is signed in but this session may not do that: a PIN session
 * reaching a credential-change endpoint, for example.
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
