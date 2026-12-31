package com.gym.backend.service;

import com.gym.backend.entity.GymSetting;
import com.gym.backend.repository.GymSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * One place to read and write the per-gym key/value settings that live in
 * gym_settings (WhatsApp credentials, Razorpay keys, …).
 *
 * Every write updates first and only inserts when nothing matched, with the
 * repository's upsert as the last word on a concurrent save: V12 made
 * (gym_id, setting_key) unique, so a second insert for the same key can no
 * longer stack a duplicate row.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GymSettingService {

    private final GymSettingRepository settingRepository;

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
     * Save one setting, creating the row if it doesn't exist yet.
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
        int updated = settingRepository.updateValue(gymId, key, value);
        if (updated == 0) {
            settingRepository.upsert(gymId, key, value, description);
            // A concurrent insert may have won the race; make sure our value is
            // the one that sticks rather than leaving a stale duplicate.
            settingRepository.updateValue(gymId, key, value);
        }
    }
}
