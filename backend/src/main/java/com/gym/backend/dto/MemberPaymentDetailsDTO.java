package com.gym.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What the member's /pay page shows before any money moves: enough to
 * recognise the bill, nothing that identifies them to a stranger who
 * forwarded the link.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberPaymentDetailsDTO {

    /** First name only — the link may have been forwarded. */
    private String memberName;
    /** Last four digits, so the member knows which number this is. */
    private String phoneMasked;
    private String gymName;
    private String planName;
    private BigDecimal amount;
    private LocalDate expiryDate;
    private long daysLeft;
    private boolean expired;
    /** Whether "Pay online" can do anything — false means pay at the desk. */
    private boolean razorpayConfigured;
}
