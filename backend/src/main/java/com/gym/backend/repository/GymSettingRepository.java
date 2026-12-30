package com.gym.backend.repository;

import com.gym.backend.entity.GymSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface GymSettingRepository extends JpaRepository<GymSetting, UUID> {

    Optional<GymSetting> findByGymIdAndSettingKey(UUID gymId, String settingKey);

    List<GymSetting> findByGymId(UUID gymId);

    /**
     * Insert a setting, or take over the row that already has this key.
     *
     * V12 made (gym_id, setting_key) unique, so the conflict target is known
     * and the loser's value is overwritten rather than dropped: the save the
     * owner just pressed is the one that sticks, and no duplicate row is left
     * behind for a later read to pick arbitrarily.
     */
    @Modifying(clearAutomatically = true)
    @Query(value = """
            INSERT INTO gym_settings (id, gym_id, setting_key, setting_value, description, created_at, updated_at)
            VALUES (gen_random_uuid(), :gymId, :key, :value, :description, now(), now())
            ON CONFLICT (gym_id, setting_key) DO UPDATE
               SET setting_value = EXCLUDED.setting_value,
                   description = EXCLUDED.description,
                   updated_at = now()
            """, nativeQuery = true)
    void upsert(@Param("gymId") UUID gymId,
                      @Param("key") String key,
                      @Param("value") String value,
                      @Param("description") String description);

    @Modifying
    @Query("UPDATE GymSetting s SET s.settingValue = :value, s.updatedAt = CURRENT_TIMESTAMP "
            + "WHERE s.gym.id = :gymId AND s.settingKey = :key")
    int updateValue(@Param("gymId") UUID gymId, @Param("key") String key, @Param("value") String value);
}
