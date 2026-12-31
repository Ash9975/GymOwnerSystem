package com.gym.backend.security;

import com.gym.backend.exception.CredentialUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts the secrets a gym pastes into its own settings — Razorpay's key
 * secret and webhook secret, per-gym WhatsApp tokens — before they reach the
 * database, and decrypts them only where the credential is actually used.
 *
 * <p>Format: {@code enc:v1:<base64 iv>:<base64 ciphertext>} with AES-256-GCM
 * (96-bit random IV, 128-bit tag appended to the ciphertext by the JCE). The
 * version prefix is what makes the migration idempotent: a value that already
 * starts with it is left alone, so running the startup pass twice, or
 * re-saving a masked round trip, can never double-encrypt anything.
 *
 * <p>The master key comes from {@code CREDENTIALS_MASTER_KEY}, a base64
 * string that decodes to exactly 32 bytes. There is no default and no
 * fallback copy of it anywhere: with the key missing, malformed, or wrong,
 * reading an encrypted value throws {@link CredentialUnavailableException}
 * rather than handing back the ciphertext, the plaintext, or an environment
 * secret that happens to be lying around.
 */
@Component
public class CredentialCipher {

    /** Marks a value as encrypted, and carries the format version. */
    public static final String PREFIX = "enc:v1:";

    /** What a secret becomes on its way to the browser. */
    public static final String MASK = "••••••••";

    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();

    @Value("${app.credentials.master-key:}")
    private String masterKeyBase64;

    /** Decoded once, on first use — @Value has not run during construction. */
    private volatile boolean keyParsed;
    private volatile SecretKey key;
    private volatile String keyProblem;

    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    /** Whether a usable master key is configured right now. */
    public boolean isUsable() {
        parseKey();
        return key != null;
    }

    /**
     * Encrypt a value that is not encrypted yet. Blank values and values that
     * already carry the prefix come back unchanged — this is what makes the
     * startup migration and a repeated settings save safe to run any number
     * of times.
     */
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank() || isEncrypted(plaintext)) {
            return plaintext;
        }
        requireKey();

        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return PREFIX + encode(iv) + ":" + encode(ciphertext);
        } catch (GeneralSecurityException e) {
            throw new CredentialUnavailableException("Could not encrypt the credential: " + e.getMessage(), e);
        }
    }

    /**
     * Read a stored value back.
     *
     * <p>A value without the prefix is a row written before encryption
     * existed; it comes back as-is, and the startup pass converts it as soon
     * as a key is configured. An encrypted value with no usable key fails
     * closed — there is no path that returns ciphertext or an environment
     * copy instead.
     */
    public String decrypt(String stored) {
        if (stored == null || stored.isEmpty() || !isEncrypted(stored)) {
            return stored;
        }
        requireKey();

        String body = stored.substring(PREFIX.length());
        int split = body.indexOf(':');
        if (split <= 0 || split == body.length() - 1) {
            throw new CredentialUnavailableException(
                    "A stored credential is not in the expected enc:v1:<iv>:<ciphertext> shape.");
        }

        byte[] iv;
        byte[] ciphertext;
        try {
            iv = Base64.getDecoder().decode(body.substring(0, split));
            ciphertext = Base64.getDecoder().decode(body.substring(split + 1));
        } catch (IllegalArgumentException e) {
            throw new CredentialUnavailableException("A stored credential is not valid base64.", e);
        }

        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            // Wrong key, tampered ciphertext and a truncated tag all land
            // here. Same answer for all of them: this deployment cannot read
            // the value, and the message says which key to fix.
            throw new CredentialUnavailableException(
                    "CREDENTIALS_MASTER_KEY does not match the key this credential was encrypted with.", e);
        }
    }

    /**
     * First four and last four characters of the plaintext, for the settings
     * screen — and nothing at all when the value cannot be decrypted: an
     * unreadable secret still must not leak its own ciphertext into an API
     * response. Never throws, so a display path stays healthy while the
     * credential itself fails closed at the point of use.
     */
    public String maskForDisplay(String stored) {
        if (stored == null || stored.isBlank()) {
            return "";
        }
        String plaintext;
        if (isEncrypted(stored)) {
            try {
                plaintext = decrypt(stored);
            } catch (CredentialUnavailableException e) {
                return MASK;
            }
        } else {
            plaintext = stored;
        }
        if (plaintext.length() <= 8) {
            return MASK;
        }
        return plaintext.substring(0, 4) + MASK + plaintext.substring(plaintext.length() - 4);
    }

    private void requireKey() {
        parseKey();
        if (key == null) {
            throw new CredentialUnavailableException(
                    "This credential is encrypted and cannot be read: " + keyProblem
                            + " Set CREDENTIALS_MASTER_KEY to the base64-encoded 32-byte key "
                            + "(openssl rand -base64 32) and restart.");
        }
    }

    private void parseKey() {
        if (keyParsed) {
            return;
        }
        synchronized (this) {
            if (keyParsed) {
                return;
            }
            String raw = masterKeyBase64;
            if (raw == null || raw.isBlank()) {
                keyProblem = "CREDENTIALS_MASTER_KEY is not set.";
            } else {
                byte[] decoded;
                try {
                    decoded = Base64.getDecoder().decode(raw.trim());
                } catch (IllegalArgumentException e) {
                    decoded = null;
                    keyProblem = "CREDENTIALS_MASTER_KEY is not valid base64.";
                }
                if (decoded != null) {
                    if (decoded.length != KEY_BYTES) {
                        keyProblem = "CREDENTIALS_MASTER_KEY decodes to " + decoded.length
                                + " bytes, not " + KEY_BYTES + ".";
                    } else {
                        key = new SecretKeySpec(decoded, "AES");
                        keyProblem = null;
                    }
                }
            }
            keyParsed = true;
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
