package com.gym.backend.repository;

import com.gym.backend.entity.Reminder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface ReminderRepository extends JpaRepository<Reminder, UUID> {

    /**
     * What the hourly sweep drains. Deliberately not filtered by gym: the
     * sweep runs on the deployment, not on one gym's behalf, and resolves
     * each reminder's gym from its member afterwards.
     */
    @Query("SELECT r FROM Reminder r WHERE r.scheduledTime <= :now AND r.status = 'PENDING'")
    List<Reminder> findDueReminders(@Param("now") LocalDateTime now);

}
