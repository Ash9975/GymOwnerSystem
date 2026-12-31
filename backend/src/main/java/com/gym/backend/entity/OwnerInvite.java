package com.gym.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One onboarding invite: the proof a stranger holds that a platform admin
 * asked for this gym to be created.
 *
 * <p>The raw token is never stored — only its SHA-256 — so a database dump
 * cannot be replayed into an account, and the token is shown exactly once,
 * on the screen that created it. Accepting consumes the row ({@code used_at}),
 * revoking or letting it expire makes the same row answer nothing, and every
 * one of those transitions is written to the audit log with the gym it
 * belongs to.
 */
@Entity
@Table(name = "owner_invites")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OwnerInvite {

    @Id
    @GeneratedValue
    private UUID id;

    /** SHA-256 of the setup token, hex. The token itself exists only in the link. */
    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    @Column(nullable = false)
    private String email;

    @Column(name = "owner_name", nullable = false)
    private String ownerName;

    @Column(name = "phone_number")
    private String phoneNumber;

    /** The gym this invite will open, created with the invite. */
    @Column(name = "gym_name", nullable = false)
    private String gymName;

    @ManyToOne
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    /** The owner in {@code invited} state, waiting for the link to be used. */
    @ManyToOne
    @JoinColumn(name = "owner_id", nullable = false)
    private Owner owner;

    /** The admin who issued it — an id, so the audit trail survives the admin. */
    @Column(name = "created_by")
    private UUID createdBy;

    /** Seven days from issue (V16); after this the link answers generically. */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Lifecycle as the list screen shows it — derived, never stored. */
    public String status() {
        if (revokedAt != null) {
            return "REVOKED";
        }
        if (usedAt != null) {
            return "ACCEPTED";
        }
        return expiresAt != null && expiresAt.isBefore(LocalDateTime.now()) ? "EXPIRED" : "PENDING";
    }

    /** Whether the link still works: issued, not revoked, not used, not expired. */
    public boolean isUsable() {
        return revokedAt == null && usedAt == null
                && expiresAt != null && !expiresAt.isBefore(LocalDateTime.now());
    }
}
