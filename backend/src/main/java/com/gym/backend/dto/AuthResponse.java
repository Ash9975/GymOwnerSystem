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
}