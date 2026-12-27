package com.gym.backend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class RazorpayOrderRequestDTO {

    @NotNull(message = "registrationId is required")
    private UUID registrationId;
}
