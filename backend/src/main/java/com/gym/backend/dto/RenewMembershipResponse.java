package com.gym.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RenewMembershipResponse {

    private UUID memberId;
    private LocalDate newExpiryDate;
    private BigDecimal amount;
    private UUID paymentId;
    private String whatsappStatus;
    private String message;
}
