package com.gym.backend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * The Razorpay credentials for a gym: whatever the owner pasted on the
 * Settings screen, falling back to the RAZORPAY_* environment / application.yml
 * values for a fresh install.
 *
 * Kept separate from the checkout logic so "are we configured" can be answered
 * for the join form without ever exposing the secret to it.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpaySettingsService {

    public static final String KEY_ID = "razorpay_key_id";
    public static final String KEY_SECRET = "razorpay_key_secret";
    public static final String KEY_WEBHOOK_SECRET = "razorpay_webhook_secret";

    /** What a stored secret is replaced with on the way out to the browser. */
    public static final String MASK = "••••••••";

    private final GymSettingService gymSettings;

    @Value("${app.razorpay.api-key:}")
    private String defaultKeyId;

    @Value("${app.razorpay.api-secret:}")
    private String defaultKeySecret;

    @Value("${app.razorpay.webhook-secret:}")
    private String defaultWebhookSecret;

    public String keyId(UUID gymId) {
        return orBlank(gymSettings.read(gymId, KEY_ID, defaultKeyId));
    }

    public String keySecret(UUID gymId) {
        return orBlank(gymSettings.read(gymId, KEY_SECRET, defaultKeySecret));
    }

    public String webhookSecret(UUID gymId) {
        return orBlank(gymSettings.read(gymId, KEY_WEBHOOK_SECRET, defaultWebhookSecret));
    }

    /** Key ID and secret are both required before a checkout can be opened. */
    public boolean isConfigured(UUID gymId) {
        return !keyId(gymId).isEmpty() && !keySecret(gymId).isEmpty();
    }

    /**
     * Persist whatever arrived non-blank. A masked echo is how the client says
     * "I didn't touch this field" — writing it back would replace a real token
     * with bullet characters.
     */
    @org.springframework.transaction.annotation.Transactional
    public void save(UUID gymId, String keyId, String keySecret, String webhookSecret) {
        saveIfPresent(gymId, KEY_ID, keyId, "Razorpay key ID");
        saveIfPresent(gymId, KEY_SECRET, keySecret, "Razorpay key secret");
        saveIfPresent(gymId, KEY_WEBHOOK_SECRET, webhookSecret, "Razorpay webhook secret");
        log.info("Razorpay credentials updated for gym {}", gymId);
    }

    private void saveIfPresent(UUID gymId, String key, String value, String description) {
        if (value == null || value.isBlank() || isMasked(value)) {
            return;
        }
        gymSettings.write(gymId, key, value.trim(), description);
    }

    private static boolean isMasked(String value) {
        return value.contains("•");
    }

    /**
     * Never echo a full secret back to the browser — a key that has been
     * displayed once is a key that ends up in a screenshot.
     */
    public static String mask(String secret) {
        if (secret == null || secret.isBlank()) {
            return "";
        }
        if (secret.length() <= 8) {
            return MASK;
        }
        return secret.substring(0, 4) + MASK + secret.substring(secret.length() - 4);
    }

    private static String orBlank(String value) {
        return value == null ? "" : value.trim();
    }
}
