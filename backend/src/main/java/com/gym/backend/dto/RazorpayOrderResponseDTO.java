package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

/**
 * What the join form needs to open Razorpay's checkout: the order to pay
 * against, the amount it will charge, and the public key to open it with.
 * The secret never leaves the server.
 */
@Data
@Builder
public class RazorpayOrderResponseDTO {
    private UUID registrationId;
    private String orderId;
    /** Price in paise — Razorpay's checkout takes the minor unit. */
    private long amount;
    private String currency;
    /** Publishable key ID, safe to hand to the browser. */
    private String keyId;
    private String name;
    private String description;
}
