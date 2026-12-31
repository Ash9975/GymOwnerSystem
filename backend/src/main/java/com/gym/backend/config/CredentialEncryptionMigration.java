package com.gym.backend.config;

import com.gym.backend.entity.Gym;
import com.gym.backend.entity.GymSetting;
import com.gym.backend.exception.CredentialUnavailableException;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.GymSettingRepository;
import com.gym.backend.security.CredentialCipher;
import com.gym.backend.service.GymSettingService;
import com.gym.backend.service.RazorpaySettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Puts the database into the state Step 8b-2 promises, on every startup, and
 * does it idempotently:
 *
 * <ol>
 *   <li><b>Encrypt what is still plaintext.</b> Any secret setting written
 *       before encryption existed is rewritten as {@code enc:v1:…}. Values
 *       already carrying the prefix are skipped, so running twice — or
 *       restarting after a partial run — changes nothing.</li>
 *   <li><b>Seed the Razorpay environment keys once.</b> On a fresh install
 *       with a single gym, RAZORPAY_* is copied into that gym's settings
 *       (secrets encrypted) and marked done. From then on the environment is
 *       never read again: this is a first-run convenience, not a fallback,
 *       and a second gym created later inherits nothing.</li>
 * </ol>
 *
 * <p>Neither job may stop the app from starting. A deployment with no
 * CREDENTIALS_MASTER_KEY gets a loud error naming the rows it could not
 * convert and keeps running; those credentials then fail closed the moment
 * something tries to use them, which is the whole point of failing closed
 * rather than falling back.
 */
@Component
@RequiredArgsConstructor
@Slf4j
// Straight after OwnerInitializer, so a fresh install's single gym already
// exists when the environment-seeding pass counts gyms.
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class CredentialEncryptionMigration implements ApplicationRunner {

    /** Marks the one gym the environment keys were seeded into, so it never happens twice. */
    public static final String SEED_MARKER = "razorpay_env_seeded";

    private final GymSettingRepository settingRepository;
    private final GymSettingService settings;
    private final CredentialCipher cipher;
    private final GymRepository gymRepository;

    @Value("${app.razorpay.api-key:}")
    private String envKeyId;

    @Value("${app.razorpay.api-secret:}")
    private String envKeySecret;

    @Value("${app.razorpay.webhook-secret:}")
    private String envWebhookSecret;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        encryptPlaintextSecrets();
        seedEnvironmentKeysOnce();
    }

    private void encryptPlaintextSecrets() {
        int encrypted = 0;
        int failed = 0;

        List<GymSetting> rows = settingRepository.findAll();
        for (GymSetting row : rows) {
            if (!GymSettingService.SECRET_KEYS.contains(row.getSettingKey())) {
                continue;
            }
            String value = row.getSettingValue();
            if (value == null || value.isBlank() || cipher.isEncrypted(value)) {
                continue;
            }
            try {
                settings.write(row.getGym() != null ? row.getGym().getId() : null,
                        row.getSettingKey(), value, row.getDescription());
                encrypted++;
            } catch (CredentialUnavailableException e) {
                failed++;
                log.error("Could not encrypt {} for gym {}: {}",
                        row.getSettingKey(), row.getGym() != null ? row.getGym().getId() : null,
                        e.getMessage());
            }
        }

        if (encrypted > 0) {
            log.info("Encrypted {} stored credential(s) at rest (enc:v1).", encrypted);
        }
        if (failed > 0) {
            log.error("{} credential(s) are still stored in plaintext because the master key is "
                    + "unavailable. Set CREDENTIALS_MASTER_KEY and restart to convert them; until "
                    + "then any attempt to *use* one of them fails closed.", failed);
        }
    }

    private void seedEnvironmentKeysOnce() {
        if (isBlank(envKeyId)) {
            return;
        }

        List<Gym> gyms = gymRepository.findAll();
        if (gyms.size() != 1) {
            log.info("RAZORPAY_* is set but there are {} gyms; the environment keys are left "
                    + "untouched. Each gym configures its own keys on the Settings screen.", gyms.size());
            return;
        }

        Gym gym = gyms.get(0);
        if (!isBlank(settings.read(gym.getId(), SEED_MARKER, null))) {
            // Already decided once. Deleting the keys later does not bring
            // the environment back — that would be a fallback wearing a hat.
            return;
        }

        if (!isBlank(settings.read(gym.getId(), RazorpaySettingsService.KEY_ID, null))) {
            // This gym already has its own keys; the environment is not
            // needed and is now ignored for good.
            settings.write(gym.getId(), SEED_MARKER, "true",
                    "RAZORPAY_* environment keys were considered once and ignored");
            log.info("Gym {} already has Razorpay keys; RAZORPAY_* environment values are ignored "
                    + "from now on.", gym.getId());
            return;
        }

        if ((!isBlank(envKeySecret) || !isBlank(envWebhookSecret)) && !cipher.isUsable()) {
            log.error("RAZORPAY_* is set but was NOT seeded into gym {}: every stored credential "
                    + "must be encrypted and CREDENTIALS_MASTER_KEY is missing or unusable. "
                    + "Set it and restart to seed once.", gym.getId());
            return;
        }

        settings.write(gym.getId(), RazorpaySettingsService.KEY_ID, envKeyId.trim(),
                "Razorpay key ID (seeded from the environment on first run)");
        if (!isBlank(envKeySecret)) {
            settings.write(gym.getId(), RazorpaySettingsService.KEY_SECRET, envKeySecret.trim(),
                    "Razorpay key secret (seeded from the environment on first run)");
        }
        if (!isBlank(envWebhookSecret)) {
            settings.write(gym.getId(), RazorpaySettingsService.KEY_WEBHOOK_SECRET,
                    envWebhookSecret.trim(),
                    "Razorpay webhook secret (seeded from the environment on first run)");
        }
        settings.write(gym.getId(), SEED_MARKER, "true",
                "RAZORPAY_* environment keys were seeded into this gym once");

        log.info("Seeded the RAZORPAY_* environment keys into gym {} once, with the secrets "
                + "encrypted. The environment is no longer read for Razorpay.", gym.getId());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
