package com.gym.backend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.UUID;

/** Owner confirms a member has paid; membership rolls forward and WhatsApp confirms. */
@Data
public class RenewMembershipRequest {

    @NotNull(message = "Member is required")
    private UUID memberId;

    /** Defaults to the plan price when omitted. */
    private BigDecimal amount;

    /** Defaults to CASH when omitted. */
    private String paymentMethod;

    private String notes;
}
