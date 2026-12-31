package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

@Data
@Builder
public class AuthResponse {
    private String token;
    private UUID ownerId;
    private String name;
    private String email;
    private String phoneNumber;
    private Long expiresAt;
    /**
     * True while the owner's gym has no plans yet — a fresh invite that
     * should land on the setup checklist rather than an empty dashboard.
     */
    private Boolean setupIncomplete;
    /** Only the platform admin may create, list or revoke invites. */
    private Boolean isPlatformAdmin;
}
