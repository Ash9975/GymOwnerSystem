package com.gym.backend.exception;

/**
 * A stored credential could not be read: the deployment has no usable
 * CREDENTIALS_MASTER_KEY, the key is malformed, or it is not the key the
 * value was encrypted with.
 *
 * <p>Thrown on purpose instead of falling back to the plaintext row or to a
 * deployment-wide environment copy — a payment or message that quietly used
 * the wrong account is worse than one that refuses to run. The handler in
 * {@code GlobalExceptionHandler} answers 503 with this message, so the
 * operator sees what to fix while the rest of the app stays up.
 */
public class CredentialUnavailableException extends RuntimeException {

    public CredentialUnavailableException(String message) {
        super(message);
    }

    public CredentialUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
