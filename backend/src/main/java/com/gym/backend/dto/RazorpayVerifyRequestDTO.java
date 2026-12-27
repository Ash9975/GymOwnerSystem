package com.gym.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

/** The three strings Razorpay's checkout hands back on a successful payment. */
@Data
public class RazorpayVerifyRequestDTO {

    @NotNull(message = "registrationId is required")
    private UUID registrationId;

    @NotBlank(message = "orderId is required")
    private String orderId;

    @NotBlank(message = "paymentId is required")
    private String paymentId;

    @NotBlank(message = "signature is required")
    private String signature;
}
