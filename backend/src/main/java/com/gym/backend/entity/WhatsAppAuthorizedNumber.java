package com.gym.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "whatsapp_authorized_numbers", uniqueConstraints = {
    @UniqueConstraint(columnNames = "phone_number")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WhatsAppAuthorizedNumber {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "is_owner")
    private Boolean isOwner = true;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "webhook_secret")
    private String webhookSecret;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}