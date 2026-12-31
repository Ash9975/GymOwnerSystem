package com.gym.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What the QR landing page gets back from {@code POST /api/public/register}.
 *
 * <p>Two outcomes, deliberately distinguishable by the form:
 *
 * <ul>
 *   <li>{@link #STATUS_REGISTERED} — a member row was created (201) and the
 *       welcome WhatsApp was attempted, whether or not a provider is
 *       configured. {@code whatsappStatus} says which: SENT, QUEUED (no
 *       provider configured, message waiting to be tapped out manually) or
 *       FAILED.</li>
 *   <li>{@link #STATUS_RENEWAL_REQUIRED} — this phone already belongs to a
 *       member of this gym (200). No second member is created, and nothing
 *       about that member is disclosed: the form is public, so a name, an
 *       expiry date, a plan or an amount in this response would be one
 *       typed number away from anyone. The generic {@code message} is the
 *       whole answer; everything else is null.</li>
 * </ul>
 *
 * <p>Never leaks member details to a stranger: the only thing a caller
 * learns is that it should check WhatsApp or contact the gym.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicRegistrationResponseDTO {

    public static final String STATUS_REGISTERED = "REGISTERED";
    public static final String STATUS_RENEWAL_REQUIRED = "RENEWAL_REQUIRED";

    /** {@link #STATUS_REGISTERED} or {@link #STATUS_RENEWAL_REQUIRED}. */
    private String status;

    /** Null on a renewal prompt — no new registration row was written. */
    private UUID registrationId;

    private UUID memberId;

    /** Written for the visitor: what happened and what to do next. */
    private String message;

    /** SENT / QUEUED / FAILED / null when no message was attempted. */
    private String whatsappStatus;

    /** wa.me link when the message is queued for a manual tap, else null. */
    private String whatsappLink;

    /** Membership validity — the date the welcome message quotes. Null on a renewal prompt. */
    private LocalDate expiryDate;

    private String planName;

    /** Fee for this plan / the outstanding renewal amount. Null on a renewal prompt. */
    private BigDecimal amountDue;
}
