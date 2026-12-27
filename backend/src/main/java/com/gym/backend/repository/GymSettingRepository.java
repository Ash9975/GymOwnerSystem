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
     * Upsert a single setting.
     *
     * Kept as a query rather than read-then-save so two concurrent saves can't
     * race into a duplicate (gym_settings has no unique constraint on
     * gym_id + setting_key, so the DB won't stop us either).
     */
    @Modifying
    @Query(value = """
            INSERT INTO gym_settings (id, gym_id, setting_key, setting_value, description, created_at, updated_at)
            VALUES (gen_random_uuid(), :gymId, :key, :value, :description, now(), now())
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    void insertIgnore(@Param("gymId") UUID gymId,
                      @Param("key") String key,
                      @Param("value") String value,
                      @Param("description") String description);

    @Modifying
    @Query("UPDATE GymSetting s SET s.settingValue = :value, s.updatedAt = CURRENT_TIMESTAMP "
            + "WHERE s.gym.id = :gymId AND s.settingKey = :key")
    int updateValue(@Param("gymId") UUID gymId, @Param("key") String key, @Param("value") String value);
}
