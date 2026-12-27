package com.gym.backend.integration.whatsapp.provider;

/** Raised when a WhatsApp driver fails to deliver. Carries the provider's own wording. */
public class WhatsAppSendException extends Exception {

    public WhatsAppSendException(String message) {
        super(message);
    }

    public WhatsAppSendException(String message, Throwable cause) {
        super(message, cause);
    }
}
