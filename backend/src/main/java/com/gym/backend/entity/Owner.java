package com.gym.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "owners", uniqueConstraints = {
    @UniqueConstraint(columnNames = "email")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Owner {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @JsonIgnore
    @Column(nullable = false)
    private String password;

    @Column(name = "phone_number", unique = true)
    private String phoneNumber;

    @Column(name = "pin")
    private String pin;

    /** Wrong PIN attempts since the last success — persisted so a restart cannot reset a lockout. */
    @Builder.Default
    @Column(name = "pin_failed_attempts", nullable = false)
    private Integer pinFailedAttempts = 0;

    /** While in the future, this owner's PIN sign-in is locked (10 minutes from the 5th wrong attempt). */
    @Column(name = "pin_locked_until")
    private LocalDateTime pinLockedUntil;

    @Builder.Default
    @Column(name = "is_active")
    private Boolean isActive = true;

    /**
     * Invite-only onboarding: {@link AccountStatus#INVITED} until the
     * one-time setup link lets the owner choose a password, then ACTIVE.
     * Login refuses an INVITED account explicitly (V16).
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false)
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    /**
     * The only account that may create, list or revoke onboarding invites.
     * The owner that already existed when invite-only onboarding arrived is
     * bootstrapped as an admin by V16; owners created from an invite are not.
     */
    @Builder.Default
    @Column(name = "is_platform_admin", nullable = false)
    private Boolean isPlatformAdmin = false;

    @ManyToOne
    @JoinColumn(name = "gym_id")
    private Gym gym;

    public enum AccountStatus {
        /** Created by an invite; cannot sign in until the setup link is used. */
        INVITED,
        /** Normal account. */
        ACTIVE
    }

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}