package com.gym.backend.service;

import com.gym.backend.entity.Gym;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.repository.GymRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * The gym reference carried by the printed QR code.
 *
 * <p>The join URL used to be {@code /register?gym=<uuid>} with the bare uuid:
 * anyone who learned a gym's id could post join requests into its pending
 * queue, and a request with no gym at all was accepted and written as a row
 * nobody could ever approve. The link now carries
 * {@code <uuid><hmac-sha256 of the uuid>}, so only a scan of a code we
 * printed can target a gym.
 *
 * <p>The token is the gym id followed by the 64 hex characters of the HMAC,
 * with no separator: the id is a fixed 36 characters, so the split is exact.
 *
 * <p>Fail closed in both directions: with no {@code QR_SIGNING_SECRET} set
 * nothing is minted and nothing is accepted, and a token whose signature,
 * gym id or gym row does not check out is a 400 — never a partial match and
 * never a fallback to "whatever gym the client named".
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GymTokenService {

    /** What every rejection says: the same answer whether it was unsigned, tampered with, or for a gym that is gone. */
    public static final String INVALID = "This gym link is not valid — scan the QR code again.";

    private static final String ALGORITHM = "HmacSHA256";

    private final GymRepository gymRepository;

    @Value("${app.qr-signing-secret:}")
    private String signingSecret;

    /** The signed token for one gym: {@code <uuid><hex hmac-sha256>}. */
    public String sign(UUID gymId) {
        if (gymId == null) {
            throw new BadRequestException("This account has no gym yet, so it has no join QR code.");
        }
        String id = gymId.toString();
        return id + hmac(id);
    }

    /**
     * The gym a public request is allowed to touch.
     *
     * @throws BadRequestException when the token is absent, unsigned, forged,
     *                             or names a gym that does not exist
     */
    public Gym resolve(String token) {
        UUID gymId = verify(token);
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new BadRequestException(INVALID));
    }

    /** Signature check only — the gym may still not exist, hence {@link #resolve}. */
    public UUID verify(String token) {
        if (token == null || token.isBlank()) {
            throw new BadRequestException(INVALID);
        }

        // 36 chars of uuid + 64 hex of hmac, nothing else.
        if (token.length() != 36 + 64) {
            throw new BadRequestException(INVALID);
        }

        String gymIdPart = token.substring(0, 36);
        String presented = token.substring(36);

        UUID gymId;
        try {
            gymId = UUID.fromString(gymIdPart);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(INVALID);
        }
        if (!gymId.toString().equals(gymIdPart)) {
            // Not the canonical lowercase hyphenated form: reject rather than
            // accept a second spelling of the same id.
            throw new BadRequestException(INVALID);
        }

        // Constant-time: a timing signal on how much of the signature matched
        // would turn a 64-hex-char guess into a search problem.
        byte[] expected = hmac(gymIdPart).getBytes(StandardCharsets.UTF_8);
        byte[] actual = presented.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new BadRequestException(INVALID);
        }
        return gymId;
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key(), ALGORITHM));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));

            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not sign the gym link", e);
        }
    }

    /**
     * The signing key. Blank means no link is minted and no link is accepted:
     * a deployment that has not chosen a secret gets a loud failure instead
     * of a link anybody could forge.
     */
    private byte[] key() {
        if (signingSecret == null || signingSecret.isBlank()) {
            log.error("QR_SIGNING_SECRET is not set — refusing to sign or verify a gym registration link. "
                    + "Set it and restart; printed QR codes will not work until then.");
            throw new IllegalStateException("QR_SIGNING_SECRET is not configured");
        }
        return signingSecret.getBytes(StandardCharsets.UTF_8);
    }
}
