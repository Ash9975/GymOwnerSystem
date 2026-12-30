package com.gym.backend.service;

import com.gym.backend.dto.MemberPaymentDetailsDTO;
import com.gym.backend.dto.RenewMembershipResponse;
import com.gym.backend.dto.RenewPaymentVerifyRequestDTO;
import com.gym.backend.dto.RazorpayOrderResponseDTO;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Payment;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.util.Money;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The online renewal a member starts from the link in their expiry reminder.
 *
 * <p>Three moves, mirroring the join flow but pointed at a person instead of
 * a request: show what is owed, open an order priced from the plan on the
 * server, then prove Razorpay actually charged it before extending anything.
 *
 * <p>The browser never names an amount and never names a member. The token
 * resolves to exactly one member, and the amount comes from that member's
 * plan — a client that could pick either could pay ₹1 for a year.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MemberPaymentService {

    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final RazorpayCheckoutService checkout;
    private final MembershipRenewalService renewalService;
    private final AuditLogService auditLogService;

    /** Everything the /pay page needs to render the bill. */
    public MemberPaymentDetailsDTO details(String token) {
        Member member = requireMember(token);
        LocalDate expiry = member.getMembershipExpiryDate();
        LocalDate today = LocalDate.now();
        long daysLeft = expiry != null ? ChronoUnit.DAYS.between(today, expiry) : 0;

        return MemberPaymentDetailsDTO.builder()
                .memberName(firstName(member.getFullName()))
                .phoneMasked(maskPhone(member.getPhoneNumber()))
                .gymName(member.getGym() != null ? member.getGym().getName() : null)
                .planName(member.getPlan() != null ? member.getPlan().getName() : "Membership")
                .amount(Money.normalize(renewalAmount(member)))
                .expiryDate(expiry)
                .daysLeft(daysLeft)
                .expired(expiry != null && expiry.isBefore(today))
                .razorpayConfigured(checkout.isConfigured(gymId(member)))
                .build();
    }

    /**
     * Open an order for this member's renewal.
     *
     * No transaction: this blocks on a call to Razorpay, and holding a member
     * row locked across it is how one slow request empties the pool.
     */
    public RazorpayOrderResponseDTO createOrder(String token) {
        Member member = requireMember(token);
        BigDecimal amount = renewalAmount(member);

        var order = checkout.createOrder(gymId(member), amount, "renew-" + member.getId());

        // Bound to this member so the signature check below can insist the
        // payment was made against the order we opened for them.
        member.setRazorpayOrderId(order.orderId());
        memberRepository.save(member);

        auditLogService.recordMember("RENEWAL_ORDER_CREATED", member.getId(),
                "Order " + order.orderId() + " for ₹" + Money.display(amount), "MEMBER_SELF",
                gymId(member));

        return RazorpayOrderResponseDTO.builder()
                .registrationId(null)
                .orderId(order.orderId())
                .amount(order.amountPaise())
                .currency(order.currency())
                .keyId(checkout.keyId(gymId(member)))
                .name(member.getGym() != null && member.getGym().getName() != null
                        ? member.getGym().getName() : "Gym membership")
                .description((member.getPlan() != null ? member.getPlan().getName() : "Membership")
                        + " renewal")
                .build();
    }
    /**
     * Confirm the checkout and roll the membership forward.
     *
     * <p>Idempotent by Razorpay's payment id: the renewal service recognises a
     * transaction it has already recorded and does nothing the second time,
     * which is what stops a retried webhook or a double-tapped "pay" from
     * granting free months.
     */
    public Map<String, Object> verify(String token, RenewPaymentVerifyRequestDTO request) {
        Member member = requireMember(token);

        // Replay of a payment already recorded: answer the same way the first
        // call did instead of erroring. The member who taps "pay" twice, or
        // whose checkout re-posts after a flaky connection, has done nothing
        // wrong and should not be told their money failed.
        var recorded = paymentRepository.findByTransactionId(request.getPaymentId());
        if (recorded.isPresent()) {
            log.info("Replayed verification for payment {} — already recorded", request.getPaymentId());
            return alreadyProcessed(member, recorded.get());
        }

        // The order has to be the one we opened for this member. Accepting
        // any order id would let a payment for someone else settle this bill.
        if (member.getRazorpayOrderId() == null
                || !member.getRazorpayOrderId().equals(request.getOrderId())) {
            throw new BadRequestException("This payment does not match the membership being renewed.");
        }

        boolean valid = checkout.verifyPaymentSignature(
                gymId(member), request.getOrderId(), request.getPaymentId(), request.getSignature());

        if (!valid) {
            log.warn("Rejected an unverifiable Razorpay signature for member {}", member.getId());
            auditLogService.recordMember("RENEWAL_VERIFICATION_REJECTED", member.getId(),
                    "Order " + request.getOrderId(), "MEMBER_SELF", gymId(member));
            throw new BadRequestException("Could not verify that payment. Nothing was recorded.");
        }

        BigDecimal amount = renewalAmount(member);
        var response = renewIdempotently(member, amount, request.getPaymentId(),
                "Paid online via the renewal link");

        // The order is spent either way — clearing it means a replayed
        // verification can't reopen a settled bill.
        member.setRazorpayOrderId(null);
        memberRepository.save(member);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("memberId", member.getId());
        out.put("newExpiryDate", response.getNewExpiryDate());
        out.put("amount", Money.normalize(response.getAmount()));
        out.put("alreadyProcessed", response.isAlreadyProcessed());
        out.put("whatsappStatus", response.getWhatsappStatus());
        out.put("message", response.getMessage());
        return out;
    }

    /**
     * The answer to give when this payment has already been turned into
     * membership time — same shape as a fresh success, so a retried call
     * cannot be told apart from the original by the caller.
     */
    private Map<String, Object> alreadyProcessed(Member member, Payment payment) {        Map<String, Object> out = new LinkedHashMap<>();
        out.put("memberId", member.getId());
        out.put("newExpiryDate", member.getMembershipExpiryDate());
        out.put("amount", Money.normalize(payment.getAmount()));
        out.put("alreadyProcessed", true);
        out.put("whatsappStatus", "SKIPPED");
        out.put("message", "This payment was already recorded — membership unchanged.");
        return out;
    }

    /**
     * Renew, treating a lost recording race as "already recorded".
     *
     * <p>The unique index on payments.transaction_id (V8) means the browser's
     * confirmation and Razorpay's webhook arriving in the same second cannot
     * both insert: the loser gets a constraint violation rather than a second
     * renewal. Reading the winner's row and answering with it keeps that race
     * invisible to the member — they see "already recorded", not a 500.
     */
    private RenewMembershipResponse renewIdempotently(Member member, BigDecimal amount,
                                                      String paymentId, String notes) {
        try {
            return renewalService.renewOnline(member, amount, Payment.PaymentMethod.RAZORPAY,
                    paymentId, notes, "MEMBER_SELF");
        } catch (DataIntegrityViolationException raceLost) {
            var winner = paymentRepository.findByTransactionId(paymentId)
                    .orElseThrow(() -> raceLost);
            var fresh = memberRepository.findById(member.getId()).orElse(member);
            log.info("Lost the recording race for payment {} — answered from the existing row", paymentId);
            return RenewMembershipResponse.builder()
                    .memberId(fresh.getId())
                    .newExpiryDate(fresh.getMembershipExpiryDate())
                    .amount(winner.getAmount())
                    .paymentId(winner.getId())
                    .whatsappStatus("SKIPPED")
                    .message("This payment was already recorded — membership unchanged.")
                    .alreadyProcessed(true)
                    .build();
        }
    }

    private Member requireMember(String token) {
        if (token == null || token.isBlank()) {
            throw new ResourceNotFoundException("Payment link", "token", token);
        }
        return memberRepository.findByPaymentToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Payment link", "token", token));
    }

    /**
     * What this renewal costs: the current plan price, falling back to the
     * amount already on the member. A gym with no price configured gets a
     * clear refusal rather than a checkout for ₹0.
     *
     * <p>Package-visible: the webhook prices the same renewal the /pay page
     * does, so a member cannot be charged one amount in the browser and
     * recorded as another when the webhook arrives first.
     */
    static BigDecimal renewalAmount(Member member) {
        if (member.getPlan() != null && member.getPlan().getBasePrice() != null
                && member.getPlan().getBasePrice().signum() > 0) {
            return member.getPlan().getBasePrice();
        }
        if (member.getMembershipAmount() != null && member.getMembershipAmount().signum() > 0) {
            return member.getMembershipAmount();
        }
        throw new BadRequestException(
                "This membership has no price set, so it cannot be paid online. Pay at the gym instead.");
    }

    private static UUID gymId(Member member) {
        return member.getGym() != null ? member.getGym().getId() : null;
    }

    /** "Priya Nair" -> "Priya": the page says who it is without spelling it out. */
    private static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "there";
        }
        String trimmed = fullName.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    /** Keeps the last four digits — enough to recognise, not enough to dial. */
    private static String maskPhone(String phone) {
        if (phone == null || phone.length() <= 4) {
            return "••••";
        }
        return "••••••" + phone.substring(phone.length() - 4);
    }
}
