package com.gym.backend.service;

import com.gym.backend.entity.Member;
import com.gym.backend.entity.Payment;
import com.gym.backend.entity.PublicRegistrationRequest;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.CredentialUnavailableException;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.repository.PublicRegistrationRequestRepository;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * The server-side half of taking money: Razorpay posts an event here whether
 * or not the member's browser stayed open to run its own confirmation.
 *
 * <p>Order of operations, and why:
 *
 *   1. parse the payload only to learn <em>which gym's</em> secret must check
 *      it — the data is untrusted until step 2 says otherwise, and using it
 *      purely to pick a key is safe;
 *   2. verify the HMAC Razorpay signs the raw body with. No secret
 *      configured means refuse, not accept: a webhook that anyone can forge
 *      is how memberships get extended without payment;
 *   3. for {@code payment.captured}, find what the order was for — a
 *      member's renewal or a join request — and record it through the same
 *      code the browser callback uses, so both paths produce identical rows;
 *   4. answer 200 once the event is understood (including "already
 *      recorded"), and 500 only for failures worth retrying. Razorpay stops
 *      retrying on 2xx, so anything unfixable is logged loudly and
 *      acknowledged rather than bounced forever.
 *
 * <p>Idempotency rests on Razorpay's payment id: it is stored as
 * payments.transaction_id, which a unique index (V8) and the renewal
 * service's pre-write check both defend.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayPaymentService {

    private final PaymentRepository paymentRepository;
    private final MemberRepository memberRepository;
    private final PublicRegistrationRequestRepository registrationRepository;
    private final MembershipRenewalService renewalService;
    private final RazorpayJoinService joinService;
    private final RazorpaySettingsService settings;
    private final AuditLogService auditLogService;

    private final Gson gson = new Gson();

    /** What to answer Razorpay with: status code plus a short body. */
    public record WebhookResult(int status, String message) {
    }

    /**
     * Verify and act on one webhook delivery.
     *
     * <p>@Transactional so a renewal's payment row and membership extension
     * land together; a failure halfway must not leave money recorded with no
     * membership time, or the reverse.
     */
    @Transactional
    public WebhookResult processWebhook(String payload, String signature) {
        JsonObject json;
        try {
            json = gson.fromJson(payload, JsonObject.class);
        } catch (Exception e) {
            json = null;
        }
        if (json == null || !json.has("event") || json.get("event").isJsonNull()) {
            return new WebhookResult(400, "Malformed payload");
        }

        String eventType = json.get("event").getAsString();
        JsonObject payment = paymentEntity(json);
        String orderId = payment != null ? text(payment, "order_id") : null;

        // Picking which secret to verify with — not yet believing a word of
        // the payload. An unreadable secret refuses the delivery instead of
        // falling back to a plaintext row or a deployment-wide key: a
        // webhook that half-verified is worse than one Razorpay retries.
        String secret;
        try {
            secret = settings.webhookSecret(gymIdForOrder(orderId));
        } catch (CredentialUnavailableException e) {
            log.error("Refusing Razorpay webhook ({}): {}", eventType, e.getMessage());
            return new WebhookResult(503, "Encryption key unavailable");
        }
        if (secret.isEmpty()) {
            log.error("Refusing Razorpay webhook ({}): no webhook secret configured. "
                    + "Set RAZORPAY_WEBHOOK_SECRET or the gym's Razorpay settings.", eventType);
            return new WebhookResult(403, "Webhook secret not configured");
        }
        if (!signatureMatches(payload, signature, secret)) {
            log.warn("Invalid Razorpay webhook signature for event {} (order {})", eventType, orderId);
            return new WebhookResult(403, "Invalid signature");
        }

        log.info("Processing Razorpay webhook event {} (order {})", eventType, orderId);

        return switch (eventType) {
            case "payment.captured", "payment.success" -> {
                if (payment == null) {
                    yield new WebhookResult(400, "Payload has no payment entity");
                }
                yield handleCaptured(payment);
            }
            case "payment.failed" -> handleFailed(payment);
            case "payment.refund" -> handleRefund(payment);
            default -> new WebhookResult(200, "Ignored event " + eventType);
        };
    }

    /**
     * The money arrived. Either the member's renewal or a join request's
     * payment gets recorded — never both, and never twice.
     */
    private WebhookResult handleCaptured(JsonObject payment) {
        String paymentId = text(payment, "id");
        String orderId = text(payment, "order_id");
        if (paymentId == null || paymentId.isBlank()) {
            return new WebhookResult(400, "Payload has no payment id");
        }

        // Razorpay retries until it sees 200; recognising a payment we
        // already hold is what turns a retry into a shrug instead of a
        // second renewal.
        if (paymentRepository.findByTransactionId(paymentId).isPresent()) {
            log.info("Webhook replay for payment {} — already recorded", paymentId);
            return new WebhookResult(200, "Already processed");
        }

        if (orderId != null && !orderId.isBlank()) {
            var member = memberRepository.findByRazorpayOrderId(orderId).orElse(null);
            if (member != null) {
                return renewFromWebhook(member, paymentId, payment);
            }

            var registration = registrationRepository.findByRazorpayOrderId(orderId).orElse(null);
            if (registration != null) {
                return recordJoinPayment(registration, orderId, paymentId);
            }
        }

        // Nothing of ours: acknowledging stops Razorpay retrying an event we
        // can never act on, while the warning says exactly what was seen.
        log.warn("Webhook payment {} references unknown order {} — nothing to record", paymentId, orderId);
        return new WebhookResult(200, "No membership matches this order");
    }

    private WebhookResult renewFromWebhook(Member member, String paymentId, JsonObject payment) {
        BigDecimal amount;
        try {
            amount = MemberPaymentService.renewalAmount(member);
        } catch (BadRequestException e) {
            // Captured but unpriced: retrying cannot fix a missing plan
            // price, so acknowledge, shout, and leave a trail for the owner.
            log.error("Payment {} captured for member {} but not recorded: {}",
                    paymentId, member.getId(), e.getMessage());
            auditLogService.recordMember("WEBHOOK_RENEWAL_FAILED", member.getId(),
                    "Payment " + paymentId + " captured but not recorded: " + e.getMessage(), "RAZORPAY",
                    member.getGym() != null ? member.getGym().getId() : null);
            return new WebhookResult(200, "Recorded for review: " + e.getMessage());
        }

        warnOnAmountMismatch(member, amount, payment);

        var response = renewalService.renewOnline(member, amount, Payment.PaymentMethod.RAZORPAY,
                paymentId, "Paid online via Razorpay webhook", "RAZORPAY");

        // The order is spent either way — same as the browser path — so no
        // later event can point at this bill again.
        member.setRazorpayOrderId(null);
        memberRepository.save(member);

        log.info("Webhook renewed member {} to {} (payment {})",
                member.getId(), response.getNewExpiryDate(), paymentId);
        return new WebhookResult(200, response.isAlreadyProcessed()
                ? "Already processed"
                : "Renewed to " + response.getNewExpiryDate());
    }

    private WebhookResult recordJoinPayment(PublicRegistrationRequest registration,
                                            String orderId, String paymentId) {
        try {
            var out = joinService.recordPayment(registration, orderId, paymentId);
            boolean already = Boolean.TRUE.equals(out.get("alreadyPaid"));
            return new WebhookResult(200, already ? "Already processed" : "Join payment recorded");
        } catch (BadRequestException e) {
            log.error("Payment {} captured for registration {} but not recorded: {}",
                    paymentId, registration.getId(), e.getMessage());
            auditLogService.record("WEBHOOK_JOIN_PAYMENT_FAILED", "PUBLIC_REGISTRATION_REQUEST",
                    registration.getId(), "Payment " + paymentId + ": " + e.getMessage(), "RAZORPAY",
                    registration.getGym() != null ? registration.getGym().getId() : null);
            return new WebhookResult(200, "Recorded for review: " + e.getMessage());
        }
    }

    private WebhookResult handleFailed(JsonObject payment) {
        if (payment == null) {
            return new WebhookResult(400, "Payload has no payment entity");
        }
        String paymentId = text(payment, "id");
        if (paymentId == null) {
            return new WebhookResult(400, "Payload has no payment id");
        }

        paymentRepository.findByTransactionId(paymentId).ifPresent(row -> {
            if (row.getPaymentStatus() != Payment.PaymentStatus.COMPLETED) {
                row.setPaymentStatus(Payment.PaymentStatus.FAILED);
                String description = text(payment, "description");
                if (description != null) {
                    row.setNotes(description);
                }
                paymentRepository.save(row);
                log.info("Payment {} marked as failed", paymentId);
            }
        });
        return new WebhookResult(200, "Noted");
    }

    private WebhookResult handleRefund(JsonObject payment) {
        if (payment == null) {
            return new WebhookResult(400, "Payload has no payment entity");
        }
        String paymentId = text(payment, "id");
        if (paymentId == null) {
            return new WebhookResult(400, "Payload has no payment id");
        }

        var maybeRow = paymentRepository.findByTransactionId(paymentId);
        if (maybeRow.isPresent()) {
            Payment row = maybeRow.get();
            row.setPaymentStatus(Payment.PaymentStatus.REFUNDED);
            paymentRepository.save(row);
            auditLogService.record("PAYMENT_REFUNDED", "PAYMENT", row.getId(),
                    "Refund reported by Razorpay for transaction " + paymentId, "RAZORPAY",
                    row.getGym() != null ? row.getGym().getId() : null);
            log.info("Payment {} marked as refunded", paymentId);
        }
        return new WebhookResult(200, "Noted");
    }

    /** The gym whose settings hold the secret for this order, if any. */
    private UUID gymIdForOrder(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return null;
        }
        var member = memberRepository.findByRazorpayOrderId(orderId).orElse(null);
        if (member != null && member.getGym() != null) {
            return member.getGym().getId();
        }
        var registration = registrationRepository.findByRazorpayOrderId(orderId).orElse(null);
        if (registration != null && registration.getGym() != null) {
            return registration.getGym().getId();
        }
        return null;
    }

    /**
     * HMAC-SHA256 of the raw body under the secret — Razorpay's scheme, and
     * deliberately not the SHA-256(body + secret) concatenation this endpoint
     * used to compute, which Razorpay never signs and which therefore
     * rejected every genuine delivery.
     *
     * <p>Compared constant-time so a caller cannot probe the secret one
     * byte-prefix at a time.
     */
    private boolean signatureMatches(String payload, String signature, String secret) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = toHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)))
                    .getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            log.error("Could not verify Razorpay webhook signature: {}", e.getMessage());
            return false;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(String.format("%02x", b));
        }
        return out.toString();
    }

    private static JsonObject paymentEntity(JsonObject json) {
        try {
            return json.getAsJsonObject("payload").getAsJsonObject("payment").getAsJsonObject("entity");
        } catch (Exception e) {
            return null;
        }
    }

    private static String text(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return null;
        }
        return obj.get(key).getAsString();
    }

    /**
     * The plan price is what the browser charged, so a webhook quoting a
     * different figure deserves a line in the log — but the plan price still
     * wins, keeping one amount for the member regardless of which path ran
     * first.
     */
    private void warnOnAmountMismatch(Member member, BigDecimal planAmount, JsonObject payment) {
        String raw = text(payment, "amount");
        if (raw == null) {
            return;
        }
        try {
            long capturedPaise = Long.parseLong(raw);
            long expectedPaise = planAmount.movePointRight(2).longValueExact();
            if (capturedPaise != expectedPaise) {
                log.warn("Webhook amount {} paise differs from plan price {} paise for member {} — recording the plan price",
                        capturedPaise, expectedPaise, member.getId());
            }
        } catch (NumberFormatException | ArithmeticException e) {
            log.warn("Could not read webhook amount '{}' for member {}", raw, member.getId());
        }
    }
}
