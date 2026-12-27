package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

/**
 * Razorpay credentials as the Settings screen sees them. Secrets are masked —
 * a key that has been displayed once is a key that ends up in a screenshot.
 */
@Data
@Builder
public class RazorpaySettingsDTO {
    private String keyId;
    private String keySecret;
    private String webhookSecret;
    /** Both key ID and secret present, so the join form can offer "Pay online". */
    private boolean configured;
}
