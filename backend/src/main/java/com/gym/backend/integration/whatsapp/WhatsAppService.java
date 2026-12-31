package com.gym.backend.integration.whatsapp;

import com.gym.backend.entity.Gym;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Owner;
import com.gym.backend.entity.WhatsAppMessageLog;
import com.gym.backend.exception.CredentialUnavailableException;
import com.gym.backend.integration.whatsapp.provider.WhatsAppProvider;
import com.gym.backend.integration.whatsapp.provider.WhatsAppProviderFactory;
import com.gym.backend.integration.whatsapp.provider.WhatsAppSendException;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.OwnerRepository;
import com.gym.backend.repository.WhatsAppMessageLogRepository;
import com.gym.backend.service.MemberPaymentLinkService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Composes the gym's WhatsApp messages and hands them to whichever driver the
 * owner selected in Settings.
 *
 * Delivery is best-effort by design: a failed message is logged with its error
 * and never interrupts the business operation that triggered it. Nobody's
 * membership should depend on Meta's uptime.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WhatsAppService {

    /**
     * Prefix the deep-link driver's queued row carries, with the wa.me URL
     * after it. Callers that need to hand the owner a tappable link read it
     * back with {@link #manualSendLink}.
     */
    public static final String MANUAL_SEND_PREFIX = "Awaiting manual send: ";

    /**
     * What goes in {@code message_id} for a deep-link send: the real payload
     * (a wa.me URL) is far too long for that column and lives in
     * {@link #MANUAL_SEND_PREFIX} instead.
     */
    public static final String MANUAL_MESSAGE_ID = "wa-link";

    private final MemberRepository memberRepository;
    private final WhatsAppMessageLogRepository messageLogRepository;
    private final WhatsAppProviderFactory providerFactory;
    private final MemberPaymentLinkService paymentLinkService;
    private final OwnerRepository ownerRepository;

    /** Welcome message on joining. */
    public WhatsAppMessageLog sendWelcomeMessage(Member member) {
        String expiry = member.getMembershipExpiryDate() != null
                ? member.getMembershipExpiryDate().toString() : "—";
        String start = member.getMembershipStartDate() != null
                ? member.getMembershipStartDate().toString() : LocalDate.now().toString();

        String gymName = member.getGym() != null && member.getGym().getName() != null
                ? member.getGym().getName() : "the gym";
        String planName = member.getPlan() != null ? member.getPlan().getName() : "Membership";

        // The fee is quoted whether or not it has been paid: on a fresh QR
        // join this is exactly the amount the visitor still owes, and falling
        // back to the plan price means a member row with no amount of its own
        // never prints ₹0.
        BigDecimal amountDue = member.getMembershipAmount() != null
                ? member.getMembershipAmount()
                : (member.getPlan() != null && member.getPlan().getBasePrice() != null
                        ? member.getPlan().getBasePrice()
                        : BigDecimal.ZERO);

        String message = String.format(
                "Hello %s!\n\n"
                        + "Welcome to %s — your membership is now active.\n\n"
                        + "Plan: %s\n"
                        + "Amount due: ₹%s\n"
                        + "Start: %s\n"
                        + "Valid till: %s\n\n"
                        + "Pay at the gym or reply here if you have any questions.\n\n"
                        + "See you on the floor!",
                member.getFullName(),
                gymName,
                planName,
                com.gym.backend.util.Money.display(amountDue),
                start,
                expiry
        );

        return sendMessage(member, message, WhatsAppMessageLog.MessageType.WELCOME);
    }

    /**
     * Expiry warning. daysBeforeExpiry 0 means "expires today".
     *
     * @param member       the member at risk
     * @param daysBeforeExpiry how far out the warning is
     * @param toOwner      when true the alert goes to the owner instead, so the
     *                     gym can chase the renewal
     */
    public WhatsAppMessageLog sendExpiryReminder(Member member, int daysBeforeExpiry, boolean toOwner) {
        String expiry = member.getMembershipExpiryDate() != null
                ? member.getMembershipExpiryDate().toString() : "a date we don't have on file";
        String daysText = daysBeforeExpiry <= 0
                ? "today"
                : "in " + daysBeforeExpiry + " day" + (daysBeforeExpiry == 1 ? "" : "s");
        String planName = member.getPlan() != null ? member.getPlan().getName() : "Membership";
        String amount = com.gym.backend.util.Money.display(member.getMembershipAmount());

        // Two distinct shapes: the member is told how to pay, the owner is told
        // who to chase. Args are passed positionally, so each format string
        // declares exactly the placeholders it uses — a mismatch here prints a
        // phone number where a date should be.
        String message = toOwner
                ? String.format(
                        "EXPIRY ALERT\n\n%s (%s) expires %s (%s).\nPlan: %s\nAmount due: ₹%s\n\nRenew before they lapse.",
                        member.getFullName(),
                        member.getPhoneNumber(),
                        expiry,
                        daysText,
                        planName,
                        amount)
                : String.format(
                        "Hi %s,\n\nYour membership expires %s (%s).\nPlan: %s\nAmount due: ₹%s\n\n%s",
                        member.getFullName(),
                        expiry,
                        daysText,
                        planName,
                        amount,
                        renewalCallToAction(member));

        WhatsAppMessageLog.MessageType type = toOwner
                ? WhatsAppMessageLog.MessageType.OWNER_ALERT
                : WhatsAppMessageLog.MessageType.EXPIRY_REMINDER;

        // Keyed to the expiry date AND the offset, so the sweep can recognise
        // a message it already sent for this cycle without also suppressing the
        // other offsets — keying on the date alone would let the 3-day notice
        // silence the far more important "expires today" one.
        // The offset is normalised here exactly as ExpiryAlertService does, so
        // the two markers agree even for already-expired members (negative
        // days, offset 0).
        int markerOffset = daysBeforeExpiry > 0 ? daysBeforeExpiry : 0;
        String marker = "expiry:" + expiry + ":d" + markerOffset;

        if (toOwner) {
            // The alert goes to the owner of *this member's* gym. Reading a
            // number from configuration instead would deliver gym B's member
            // name, phone, expiry and amount to whoever owns the deployment's
            // single configured number — gym A's owner, in a two-gym install.
            String owner = ownerRecipient(member);
            if (owner == null || owner.isBlank()) {
                log.warn("No owner or gym phone on file for gym {}; expiry alert for member {} skipped",
                        member.getGym() != null ? member.getGym().getId() : null, member.getId());
                // Still written as a FAILED row, with the same dedup marker a
                // real send would carry: an alert the owner never hears about
                // is worse than one visible in the log, and one row per expiry
                // cycle is enough — without the marker the sweep would stack a
                // fresh failure every run.
                return logSkippedOwnerAlert(member, message, type, marker);
            }
            return sendMessageTo(owner, message, type, member, marker);
        }
        return sendMessageTo(member.getPhoneNumber(), message, type, member, marker);
    }

    /**
     * Who hears about a lapse at this gym: the owner of that gym first, the
     * gym's own front-desk number if no owner has one. Null when neither
     * exists — the caller skips rather than guessing at a number.
     */
    private String ownerRecipient(Member member) {
        Gym gym = member.getGym();
        if (gym == null) {
            return null;
        }

        String ownerPhone = ownerRepository.findByGymId(gym.getId()).stream()
                .filter(o -> o.getIsActive() == null || o.getIsActive())
                .map(Owner::getPhoneNumber)
                .filter(number -> number != null && !number.isBlank())
                .findFirst()
                .orElse(null);

        return ownerPhone != null ? ownerPhone : gym.getPhoneNumber();
    }

    /** Backwards-compatible overload: the member-facing reminder. */
    public WhatsAppMessageLog sendExpiryReminder(Member member, int daysBeforeExpiry) {
        return sendExpiryReminder(member, daysBeforeExpiry, false);
    }

    /**
     * How a member actually pays, given in the reminder itself.
     *
     * <p>The link is the whole point of the message — a reminder that only
     * says "you owe money" makes the member do the work of finding the page.
     * Minting it is best-effort: a failure here must not cost the member their
     * warning that the membership is about to lapse, so they get the desk
     * fallback instead.
     */
    private String renewalCallToAction(Member member) {
        String link;
        try {
            link = paymentLinkService.linkFor(member);
        } catch (Exception e) {
            log.warn("Could not build a payment link for member {}: {}",
                    member.getId(), e.getMessage());
            link = null;
        }

        if (link == null || link.isBlank()) {
            return "Renew to keep your access — reply here or pay at the desk.";
        }
        return "Pay online in a minute:\n" + link
                + "\n\nOr pay at the desk — reply here if you have any questions.";
    }

    /**
     * Payment confirmation — the "paid" message the owner sends after taking a
     * renewal, which re-activates the membership and tells the member they're
     * covered for another cycle.
     */
    public WhatsAppMessageLog sendPaymentConfirmation(Member member, BigDecimal amount, String paymentMethod) {
        String expiry = member.getMembershipExpiryDate() != null
                ? member.getMembershipExpiryDate().toString() : "—";

        String message = String.format(
                "Hi %s,\n\nPayment of ₹%s received — thank you!\nMethod: %s\nYour membership is active until %s.\n\nSee you at the gym!",
                member.getFullName(),
                amount != null ? com.gym.backend.util.Money.display(amount) : "0",
                paymentMethod != null ? paymentMethod : "—",
                expiry
        );

        return sendMessage(member, message, WhatsAppMessageLog.MessageType.PAYMENT_CONFIRMATION);
    }

    /** Send to a member, logging against their record. */
    public WhatsAppMessageLog sendMessage(Member member, String message, WhatsAppMessageLog.MessageType messageType) {
        if (member == null) {
            return logFailure(null, null, message, messageType, "No member supplied");
        }
        return sendMessageTo(member.getPhoneNumber(), message, messageType, member, null);
    }

    /**
     * Send to a bare phone number with no member attached — used by the
     * webhook command replies, which answer whoever messaged the gym's
     * WhatsApp number and may not be a member at all. The caller passes the
     * gym because there is no member to derive it from.
     */
    public WhatsAppMessageLog sendMessage(String phoneNumber, String message,
                                          WhatsAppMessageLog.MessageType messageType) {
        return sendMessage(phoneNumber, message, messageType, null);
    }

    /** As above, attributed to a gym so the log row can be scoped (V13). */
    public WhatsAppMessageLog sendMessage(String phoneNumber, String message,
                                          WhatsAppMessageLog.MessageType messageType,
                                          UUID gymId) {
        return sendMessageTo(phoneNumber, message, messageType, null, null, gymId);
    }

    public WhatsAppMessageLog sendMessageTo(String phoneNumber, String message,
                                            WhatsAppMessageLog.MessageType messageType,
                                            Member member) {
        return sendMessageTo(phoneNumber, message, messageType, member, null);
    }

    /**
     * Core send. Every message — whatever the driver — ends up in
     * whatsapp_message_logs with its real status, so the owner has one honest
     * audit trail across Meta, Twilio and the manual deep link.
     *
     * @param marker optional tag folded into metadata so callers can recognise
     *               their own message later (the expiry sweep dedupes on it)
     * @param gymId  which gym the row belongs to; taken from the member when
     *               the caller passes none
     */
    public WhatsAppMessageLog sendMessageTo(String phoneNumber, String message,
                                            WhatsAppMessageLog.MessageType messageType,
                                            Member member,
                                            String marker) {
        UUID gymId = member != null && member.getGym() != null ? member.getGym().getId() : null;
        return sendMessageTo(phoneNumber, message, messageType, member, marker, gymId);
    }

    public WhatsAppMessageLog sendMessageTo(String phoneNumber, String message,
                                            WhatsAppMessageLog.MessageType messageType,
                                            Member member,
                                            String marker,
                                            UUID gymId) {
        if (gymId == null && member != null && member.getGym() != null) {
            gymId = member.getGym().getId();
        }

        if (phoneNumber == null || phoneNumber.isBlank()) {
            return logFailure(member, gymId, message, messageType, "Recipient has no phone number");
        }

        WhatsAppProvider provider;
        try {
            provider = providerFactory.resolve(gymId);
        } catch (CredentialUnavailableException e) {
            // The gym's own token is stored encrypted and this deployment
            // cannot read it. Fail closed — no message is quietly handed to
            // the shared sender or another gym's account — and record why,
            // so the sweep keeps running instead of dying on the first row.
            log.error("WhatsApp send refused for gym {}: {}", gymId, e.getMessage());
            return logFailure(member, gymId, message, messageType,
                    "WhatsApp credential unavailable: " + e.getMessage());
        }

        try {
            String providerMessageId = provider.send(phoneNumber, message);

            // The deep-link driver doesn't actually send — it returns a URL for
            // the owner to tap. Recording it as SENT would be a lie in the log,
            // and recording it as FAILED would claim the gym's WhatsApp is
            // broken when in fact nothing was ever attempted. QUEUED is the
            // honest state: no provider is configured, the message is written
            // down and waiting.
            boolean manualTap = provider.id().equals(
                    com.gym.backend.integration.whatsapp.provider.WaLinkProvider.ID);

            WhatsAppMessageLog.WhatsAppMessageLogBuilder builder = WhatsAppMessageLog.builder()
                    .member(member)
                    .gymId(gymId)
                    // The deep-link driver's "id" IS the whole wa.me URL, and
                    // message_id is varchar(255): URL-encoded, a welcome with
                    // a gym name, plan and amount blows past it and the insert
                    // takes the entire registration down with it. The URL
                    // stays in full in error_message — that is what
                    // manualSendLink reads — so message_id only needs a short,
                    // stable marker here.
                    .messageId(manualTap ? MANUAL_MESSAGE_ID : providerMessageId)
                    .recipientPhone(phoneNumber)
                    .messageType(messageType)
                    .content(message)
                    .status(manualTap
                            ? WhatsAppMessageLog.MessageStatus.QUEUED
                            : WhatsAppMessageLog.MessageStatus.SENT)
                    .sentTime(manualTap ? null : LocalDateTime.now())
                    .metadata(marker != null
                            ? "provider=" + provider.id() + " " + marker
                            : "provider=" + provider.id());

            if (manualTap) {
                builder.errorMessage(MANUAL_SEND_PREFIX + providerMessageId);
            }

            return messageLogRepository.save(builder.build());

        } catch (WhatsAppSendException e) {
            log.warn("WhatsApp send to {} via {} failed: {}", phoneNumber, provider.id(), e.getMessage());
            return logFailure(member, gymId, message, messageType,
                    "[" + provider.id() + "] " + e.getMessage());
        } catch (Exception e) {
            // Unexpected failure (bad number format, DB hiccup) — still log it
            // rather than letting it bubble into the business operation.
            log.error("Unexpected WhatsApp failure for {}", phoneNumber, e);
            return logFailure(member, gymId, message, messageType, e.getMessage());
        }
    }

    /**
     * The wa.me link for a message the owner still has to send by hand, or
     * null when the driver sent it on its own.
     */
    public static String manualSendLink(WhatsAppMessageLog logEntry) {
        if (logEntry == null || logEntry.getErrorMessage() == null
                || !logEntry.getErrorMessage().startsWith(MANUAL_SEND_PREFIX)) {
            return null;
        }
        return logEntry.getErrorMessage().substring(MANUAL_SEND_PREFIX.length());
    }

    private WhatsAppMessageLog logFailure(Member member, UUID gymId, String message,
                                          WhatsAppMessageLog.MessageType messageType, String error) {
        return logFailure(member, gymId,
                member != null && member.getPhoneNumber() != null
                        ? member.getPhoneNumber() : "unknown",
                message, messageType, error, null);
    }

    /**
     * The owner alert nobody could be sent to. Recorded with "unknown" as the
     * recipient — putting the member's own number there would read like a
     * message that went to them — and carrying the sweep's marker so the
     * next run recognises it rather than logging the same failure again.
     */
    private WhatsAppMessageLog logSkippedOwnerAlert(Member member, String message,
                                                    WhatsAppMessageLog.MessageType messageType,
                                                    String marker) {
        return logFailure(member,
                member != null && member.getGym() != null ? member.getGym().getId() : null,
                "unknown", message, messageType,
                "No owner or gym phone on file for this gym", marker);
    }

    private WhatsAppMessageLog logFailure(Member member, UUID gymId, String recipientPhone,
                                          String message, WhatsAppMessageLog.MessageType messageType,
                                          String error, String marker) {
        if (gymId == null && member != null && member.getGym() != null) {
            gymId = member.getGym().getId();
        }
        return messageLogRepository.save(WhatsAppMessageLog.builder()
                .member(member)
                .gymId(gymId)
                .messageId("none")
                .recipientPhone(recipientPhone)
                .messageType(messageType)
                .content(message)
                .status(WhatsAppMessageLog.MessageStatus.FAILED)
                .errorMessage(error)
                .metadata(marker)
                .createdAt(LocalDateTime.now())
                .build());
    }

    /** Convenience for callers that only have an id. */
    public WhatsAppMessageLog sendWelcomeMessage(UUID memberId) {
        return memberRepository.findById(memberId)
                .map(this::sendWelcomeMessage)
                .orElseGet(() -> logFailure(null, null, "", WhatsAppMessageLog.MessageType.WELCOME,
                        "Member " + memberId + " not found"));
    }
}
