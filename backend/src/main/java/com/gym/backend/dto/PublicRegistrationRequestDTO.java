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

    /**
     * Shape only: digits with an optional country code and separators. The
     * real check — "is this an Indian mobile?" — lives in PhoneNumberUtil and
     * runs in the service, because a regex cannot tell a landline from a
     * mobile and the visitor deserves a message that says which one they
     * typed.
     */
    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "^\\+?[0-9][0-9 +\\-()]{8,19}$",
            message = "Phone number must be 9-20 digits, optionally starting with +91")
    private String phoneNumber;

    @Email
    private String email;

    @NotNull(message = "Plan selection is required")
    private UUID selectedPlanId;

    private String notes;

    /**
     * Signed gym token, not a bare id: {@code <uuid><hmac-sha256>}, exactly
     * as it appears in the printed QR code. A plain uuid is rejected — the
     * client does not get to name the gym it is joining (see GymTokenService).
     */
    private String gymId;

    /**
     * CASH or RAZORPAY. Ignored when absent so older clients keep working —
     * it only ever defaults, never rejects.
     */
    @Pattern(regexp = "^(CASH|RAZORPAY)$",
            message = "paymentMethod must be CASH or RAZORPAY")
    private String paymentMethod;
}
