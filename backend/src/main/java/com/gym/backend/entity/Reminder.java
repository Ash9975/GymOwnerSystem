package com.gym.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "reminders", indexes = {
    @Index(name = "idx_reminders_member_id", columnList = "member_id"),
    @Index(name = "idx_reminders_scheduled_time", columnList = "scheduled_time"),
    @Index(name = "idx_reminders_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Reminder {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "member_id")
    private Member member;

    /** Which gym this reminder belongs to (V13), derived from the member. */
    @Column(name = "gym_id")
    private UUID gymId;

    @Column(name = "reminder_type", nullable = false)
    @Enumerated(EnumType.STRING)
    private ReminderType reminderType;

    @Column(name = "scheduled_time", nullable = false)
    private LocalDateTime scheduledTime;

    @Column(name = "sent_time")
    private LocalDateTime sentTime;

    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    private ReminderStatus status = ReminderStatus.PENDING;

    @Column(name = "message_content")
    private String messageContent;

    @Column(name = "retry_count")
    private Integer retryCount = 0;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "whatsapp_message_id")
    private String whatsappMessageId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public enum ReminderType {
        EXPIRY_REMINDER, PAYMENT_REMINDER, WELCOME_MESSAGE
    }

    public enum ReminderStatus {
        PENDING, SENT, FAILED, CANCELLED
    }
}