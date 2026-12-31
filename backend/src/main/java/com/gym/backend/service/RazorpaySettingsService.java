package com.gym.backend.service;

import com.gym.backend.security.CredentialCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * The Razorpay credentials for a gym: whatever the owner pasted on the
 * Settings screen, and nothing else.
 *
 * <p>There is deliberately no fallback to RAZORPAY_* environment values. A
 * gym without its own keys answers "not configured" and refuses to take
 * money, because inheriting a deployment-wide Razorpay account would charge
 * one gym's members into another account and make the webhook signature
 * unverifiable for every gym but the one that owns it. The environment
 * variables still exist, but only to seed the single gym of a fresh install
 * once — see {@code CredentialEncryptionMigration} — after which they are
 * never read again.
 *
 * <p>Secrets are stored encrypted (Step 8b-2) and decrypted only inside the
 * methods that hand them to Razorpay; the settings screen gets the masked
 * form and never sees the plaintext.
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
    private final CredentialCipher cipher;

    /** The publishable key id — an identifier, so it stays readable. */
    public String keyId(UUID gymId) {
        return orBlank(gymSettings.read(gymId, KEY_ID, ""));
    }

    /**
     * The secret Razorpay signs and authenticates with, decrypted. Throws
     * rather than returning anything else when the master key is missing or
     * wrong: a payment must fail closed, never fall back to a plaintext row
     * or to a deployment-wide environment copy.
     */
    public String keySecret(UUID gymId) {
        return cipher.decrypt(orBlank(gymSettings.read(gymId, KEY_SECRET, "")));
    }

    /** The webhook secret, decrypted on the same fail-closed terms. */
    public String webhookSecret(UUID gymId) {
        return cipher.decrypt(orBlank(gymSettings.read(gymId, KEY_WEBHOOK_SECRET, "")));
    }

    /**
     * Key ID and secret are both required before a checkout can be opened.
     *
     * <p>Presence, not decryption: this answers the join form's "can this gym
     * take online payments?" and must stay healthy on a deployment whose
     * master key is temporarily wrong. The use of the credential is where the
     * key is needed, and that is where it fails closed.
     */
    public boolean isConfigured(UUID gymId) {
        return !keyId(gymId).isEmpty() && !raw(gymId, KEY_SECRET).isEmpty();
    }

    /** The key secret as the settings screen shows it: first four and last four. */
    public String maskedKeySecret(UUID gymId) {
        return cipher.maskForDisplay(raw(gymId, KEY_SECRET));
    }

    /** The webhook secret as the settings screen shows it. */
    public String maskedWebhookSecret(UUID gymId) {
        return cipher.maskForDisplay(raw(gymId, KEY_WEBHOOK_SECRET));
    }

    /**
     * Persist whatever arrived non-blank. A masked echo is how the client says
     * "I didn't touch this field" — writing it back would replace a real token
     * with bullet characters. Secret keys are encrypted by GymSettingService
     * on the way in.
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

    private String raw(UUID gymId, String key) {
        return orBlank(gymSettings.read(gymId, key, ""));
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
