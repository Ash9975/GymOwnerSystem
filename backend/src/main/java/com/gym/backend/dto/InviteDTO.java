package com.gym.backend.dto;

import com.gym.backend.entity.OwnerInvite;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One invite as the list screen shows it. The token is deliberately absent:
 * it exists once, in the response that created the invite, and is never
 * recoverable afterwards — only its hash is stored.
 */
@Data
@Builder
public class InviteDTO {
    private UUID id;
    private String email;
    private String ownerName;
    private String phoneNumber;
    private String gymName;
    /** PENDING, ACCEPTED, EXPIRED or REVOKED. */
    private String status;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;

    public static InviteDTO from(OwnerInvite invite) {
        return InviteDTO.builder()
                .id(invite.getId())
                .email(invite.getEmail())
                .ownerName(invite.getOwnerName())
                .phoneNumber(invite.getPhoneNumber())
                .gymName(invite.getGymName())
                .status(invite.status())
                .expiresAt(invite.getExpiresAt())
                .createdAt(invite.getCreatedAt())
                .build();
    }
}
