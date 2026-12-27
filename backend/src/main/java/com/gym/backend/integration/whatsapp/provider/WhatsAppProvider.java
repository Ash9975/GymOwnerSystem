package com.gym.backend.integration.whatsapp.provider;

/**
 * One way of getting a message onto WhatsApp.
 *
 * The gym owner picks a driver in Settings; everything upstream (welcome
 * messages, expiry alerts, the owner's "paid" confirmation) talks only to this
 * interface, so swapping Meta for Twilio is a dropdown, not a rewrite.
 */
public interface WhatsAppProvider {

    /** Stable key stored in gym_settings.whatsapp_provider. */
    String id();

    /** Human label for the settings UI. */
    String displayName();

    /**
     * Send a plain-text message.
     *
     * @param recipientPhone E.164-ish digits, e.g. 919876543210
     * @param message        raw message body, no template wrapping
     * @return the provider's message id, used as the log reference
     * @throws WhatsAppSendException when the provider rejects or cannot reach
     *                               the recipient — callers log it, they don't
     *                               swallow it
     */
    String send(String recipientPhone, String message) throws WhatsAppSendException;

    /**
     * Whether this driver is ready to send.
     *
     * A driver with no credentials configured returns false rather than
     * throwing, so the settings page can show "not configured" instead of a
     * stack trace.
     */
    boolean isConfigured();
}
