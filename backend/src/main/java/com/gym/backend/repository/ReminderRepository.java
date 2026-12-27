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

    List<Reminder> findByStatus(Reminder.ReminderStatus status);

    @Query("SELECT r FROM Reminder r WHERE r.scheduledTime <= :now AND r.status = 'PENDING'")
    List<Reminder> findDueReminders(@Param("now") LocalDateTime now);

    @Query("SELECT r FROM Reminder r WHERE r.member.id = :memberId AND r.reminderType = :type")
    List<Reminder> findByMemberIdAndType(@Param("memberId") UUID memberId, @Param("type") Reminder.ReminderType type);

    @Query("SELECT r FROM Reminder r WHERE r.scheduledTime BETWEEN :start AND :end")
    List<Reminder> findByScheduledTimeBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
}