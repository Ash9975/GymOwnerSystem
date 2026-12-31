package com.gym.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * What the platform admin fills in to open a gym: who owns it, how to reach
 * them on WhatsApp, and what it is called. All four are required — an
 * invite that cannot be delivered or named is not an invite.
 */
@Data
public class CreateInviteRequest {

    @NotBlank(message = "Owner name is required")
    @Size(max = 100, message = "Owner name must be at most 100 characters")
    private String ownerName;

    @NotBlank(message = "Email is required")
    @Email(message = "Enter a valid email address")
    @Size(max = 254, message = "Email must be at most 254 characters")
    private String email;

    @NotBlank(message = "WhatsApp phone number is required")
    @Size(max = 20, message = "Phone number must be at most 20 characters")
    private String phoneNumber;

    @NotBlank(message = "Gym name is required")
    @Size(max = 100, message = "Gym name must be at most 100 characters")
    private String gymName;
}
