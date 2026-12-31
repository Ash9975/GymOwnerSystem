package com.gym.backend.service;

import com.gym.backend.entity.GymSetting;
import com.gym.backend.integration.whatsapp.provider.WhatsAppProviderFactory;
import com.gym.backend.repository.GymSettingRepository;
import com.gym.backend.security.CredentialCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

/**
 * One place to read and write the per-gym key/value settings that live in
 * gym_settings (WhatsApp credentials, Razorpay keys, …).
 *
 * <p>Secret values ({@link #SECRET_KEYS}) are encrypted with
 * {@link CredentialCipher} on the way in, so {@link #read} hands back
 * ciphertext for those keys on the way out. Read the value where the
 * credential is actually used and decrypt it there — nothing that merely
 * displays or lists settings should ever need the master key.
 *
 * Every write updates first and only inserts when nothing matched, with
 * the repository's upsert as the last word on a concurrent save: V12 made
 * (gym_id, setting_key) unique, so a second insert for the same key can no
 * longer stack a duplicate row.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GymSettingService {

    /**
     * Settings whose value is a credential. Everything else — driver choice,
     * phone number ids, key ids — is an identifier: it has to stay readable
     * for the settings screen and for an operator looking at the row, so it
     * is stored as typed.
     */
    public static final Set<String> SECRET_KEYS = Set.of(
            RazorpaySettingsService.KEY_SECRET,
            RazorpaySettingsService.KEY_WEBHOOK_SECRET,
            WhatsAppProviderFactory.KEY_META_TOKEN,
            WhatsAppProviderFactory.KEY_TWILIO_TOKEN
    );

    private final GymSettingRepository settingRepository;
    private final CredentialCipher cipher;

    /** Stored value, or {@code fallback} when the gym never set it. */
    public String read(UUID gymId, String key, String fallback) {
        if (gymId == null) {
            return fallback;
        }
        return settingRepository.findByGymIdAndSettingKey(gymId, key)
                .map(GymSetting::getSettingValue)
                .filter(v -> v != null && !v.isBlank())
                .orElse(fallback);
    }

    /**
     * Save one setting, creating the row if it doesn't exist yet. Secret keys
     * are encrypted here — the single write path every settings screen and
     * service goes through, so a credential added later cannot quietly miss
     * the encryption.
     *
     * @Transactional is load-bearing: both repository helpers are @Modifying
     * queries, and Hibernate refuses to run an update/delete outside a
     * transaction — without this the settings screen 500s on save.
     */
    @Transactional
    public void write(UUID gymId, String key, String value, String description) {
        if (gymId == null) {
            return;
        }
        String stored = SECRET_KEYS.contains(key) ? cipher.encrypt(value) : value;
        int updated = settingRepository.updateValue(gymId, key, stored);
        if (updated == 0) {
            settingRepository.upsert(gymId, key, stored, description);
            // A concurrent insert may have won the race; make sure our value is
            // the one that sticks rather than leaving a stale duplicate.
            settingRepository.updateValue(gymId, key, stored);
        }
    }
}
