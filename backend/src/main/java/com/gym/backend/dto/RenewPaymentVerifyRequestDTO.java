package com.gym.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * The three strings Razorpay's checkout hands back, for a renewal rather
 * than a join — there is no join request here, so no registrationId.
 */
@Data
public class RenewPaymentVerifyRequestDTO {

    @NotBlank(message = "orderId is required")
    private String orderId;

    @NotBlank(message = "paymentId is required")
    private String paymentId;

    @NotBlank(message = "signature is required")
    private String signature;
}
