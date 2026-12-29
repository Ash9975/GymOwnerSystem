package com.gym.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * Sets the dashboard PIN. Required when changing an existing PIN; the
 * first PIN is set with the password session that is already open.
 */
@Data
public class PinSetRequest {

    @NotBlank(message = "PIN is required")
    @Pattern(regexp = "\\d{4,6}", message = "PIN must be 4 to 6 digits")
    private String pin;

    @Pattern(regexp = "\\d{4,6}", message = "Current PIN must be 4 to 6 digits")
    private String currentPin;
}
