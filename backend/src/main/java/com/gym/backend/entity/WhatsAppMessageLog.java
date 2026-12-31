package com.gym.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "whatsapp_message_logs", indexes = {
    @Index(name = "idx_whatsapp_member_id", columnList = "member_id"),
    @Index(name = "idx_whatsapp_message_id", columnList = "message_id"),
    @Index(name = "idx_whatsapp_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WhatsAppMessageLog {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "member_id")
    private Member member;

    /**
     * Which gym this message belongs to (V13). Derived from the member when
     * there is one, passed in explicitly for a message sent to a bare number
     * — a WhatsApp command reply has no member to join through.
     */
    @Column(name = "gym_id")
    private UUID gymId;

    @Column(name = "message_id", nullable = false)
    private String messageId;
    @Column(name = "recipient_phone", nullable = false)
    private String recipientPhone;

    @Column(name = "message_type", nullable = false)
    @Enumerated(EnumType.STRING)
    private MessageType messageType;

    @Column(name = "content")
    private String content;

    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    private MessageStatus status = MessageStatus.SENT;

    @Column(name = "sent_time")
    private LocalDateTime sentTime;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "metadata")
    private String metadata;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public enum MessageType {
        WELCOME, EXPIRY_REMINDER, PAYMENT_CONFIRMATION, PAYMENT_REMINDER,
        OWNER_ALERT, OWNER_COMMAND_RESPONSE
    }

    public enum MessageStatus {
        /**
         * Accepted and written to the log, but nothing has been handed to a
         * provider yet — no provider is configured, so the message waits for
         * the owner to tap it out from the stored link (or for credentials to
         * be added). Never a failure: the business operation that triggered it
         * succeeded regardless.
         */
        QUEUED,
        SENT, DELIVERED, READ, FAILED, PENDING
    }
}