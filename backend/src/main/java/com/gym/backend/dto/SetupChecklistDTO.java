package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

/**
 * The four things a brand-new gym needs before it can run, answered live
 * from the owner's own gym. The setup checklist page renders these as four
 * ticks; {@code complete} is all four, and is what the page uses to stop
 * nagging.
 */
@Data
@Builder
public class SetupChecklistDTO {
    /** Membership plans this gym has — 0 means it has never been set up. */
    private long planCount;
    private boolean plansConfigured;
    /** This gym's own Razorpay keys are in place. */
    private boolean razorpayConfigured;
    /** The owner has chosen a dashboard PIN. */
    private boolean pinConfigured;
    /** The deployment can mint signed join links, so the QR can be printed. */
    private boolean qrSigningConfigured;
    private boolean complete;
}
