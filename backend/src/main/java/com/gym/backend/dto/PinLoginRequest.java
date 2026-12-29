package com.gym.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * Quick PIN sign-in for the dashboard. The email identifies which owner
 * the PIN is checked against — never a global "the PIN".
 */
@Data
public class PinLoginRequest {

    @NotBlank(message = "Email is required")
    private String email;

    @NotBlank(message = "PIN is required")
    @Pattern(regexp = "\\d{4,6}", message = "PIN must be 4 to 6 digits")
    private String pin;
}
