package com.gym.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.UUID;

@Data
public class PublicRegistrationRequestDTO {

    @NotBlank(message = "Full name is required")
    private String fullName;

    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "^[0-9]{10,15}$", message = "Phone number must be 10-15 digits")
    private String phoneNumber;

    @Email
    private String email;

    @NotNull(message = "Plan selection is required")
    private UUID selectedPlanId;

    private String notes;
    private UUID gymId;

    /**
     * CASH or RAZORPAY. Ignored when absent so older clients keep working —
     * it only ever defaults, never rejects.
     */
    @Pattern(regexp = "^(CASH|RAZORPAY)$",
            message = "paymentMethod must be CASH or RAZORPAY")
    private String paymentMethod;
}