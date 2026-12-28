package com.gym.backend.service;

import com.gym.backend.dto.RazorpayOrderResponseDTO;
import com.gym.backend.dto.RazorpayVerifyRequestDTO;
import com.gym.backend.entity.MembershipPlan;
import com.gym.backend.entity.Payment;
import com.gym.backend.entity.PublicRegistrationRequest;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.MembershipPlanRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.repository.PublicRegistrationRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The online-payment half of the QR join flow.
 *
 * Order of events, and why:
 *
 *   1. visitor submits the form  -> registration row (PENDING), money not taken
 *   2. visitor picks "Pay online" -> a Razorpay order for the plan price
 *   3. Razorpay checkout succeeds -> signature verified here, payment recorded
 *   4. owner taps Approve         -> member created and *that* payment attached
 *
 * Step 4 deliberately still exists: paying proves the money arrived, it does
 * not prove the person should be let in. Recording the payment at step 3 is
 * what makes it show up on the dashboard immediately, and attaching it at
 * step 4 is what stops the fee being recorded twice.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayJoinService {

    private final PublicRegistrationRequestRepository registrationRepository;
    private final MembershipPlanRepository planRepository;
    private final PaymentRepository paymentRepository;
    private final RazorpayCheckoutService checkout;

    /** Does this gym have keys? Asked by the join form before offering the option. */
    public Map<String, Object> status(UUID gymId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configured", checkout.isConfigured(gymId));
        return out;
    }

    /**
     * Open an order against an existing join request.
     *
     * No transaction: this makes a blocking call out to Razorpay, and holding
     * a database row locked across a network round trip is how a checkout
     * endpoint turns into a connection-pool outage.
     */
    public RazorpayOrderResponseDTO createOrder(UUID registrationId) {
        PublicRegistrationRequest registration = loadRegistration(registrationId);
        requirePending(registration);

        MembershipPlan plan = planFor(registration);
        BigDecimal amount = plan.getBasePrice() != null ? plan.getBasePrice() : BigDecimal.ZERO;
        if (amount.signum() <= 0) {
            throw new BadRequestException("This plan has no price set, so it cannot be paid online.");
        }

        var order = checkout.createOrder(
                registration.getGym() != null ? registration.getGym().getId() : null,
                amount,
                "join-" + registration.getId());

        // Store the order so the verification below can be bound to it — a
        // signature for some other order must not be able to mark this join paid.
        registration.setRazorpayOrderId(order.orderId());
        registrationRepository.save(registration);

        return RazorpayOrderResponseDTO.builder()
                .registrationId(registration.getId())
                .orderId(order.orderId())
                .amount(order.amountPaise())
                .currency(order.currency())
                .keyId(settingsKeyId(registration))
                .name("Gym membership")
                .description(plan.getName() + " — " + plan.getDurationMonths() + " month(s)")
                .build();
    }

    /**
     * Confirm the checkout and record the money.
     *
     * @Transactional is safe here (no outbound call) and load-bearing: the
     * registration's payment id and the payment row have to land together, or
     * a crash in between leaves a join that looks unpaid but was charged.
     */
    @Transactional
    public Map<String, Object> verify(RazorpayVerifyRequestDTO request) {
        PublicRegistrationRequest registration = loadRegistration(request.getRegistrationId());

        if (registration.getGym() == null) {
            throw new BadRequestException("This join request is not linked to a gym.");
        }

        if (registration.getRazorpayOrderId() == null
                || !registration.getRazorpayOrderId().equals(request.getOrderId())) {
            throw new BadRequestException("This payment does not match the join request.");
        }

        boolean valid = checkout.verifyPaymentSignature(
                registration.getGym().getId(),
                request.getOrderId(),
                request.getPaymentId(),
                request.getSignature());

        if (!valid) {
            log.warn("Rejected an unverifiable Razorpay signature for registration {}", registration.getId());
            throw new BadRequestException("Could not verify that payment. Nothing was recorded.");
        }

        return recordPayment(registration, request.getOrderId(), request.getPaymentId());
    }

    /**
     * Record the money and mark the join paid — the half of {@link #verify}
     * that runs after the signature has been proven.
     *
     * <p>Public because the Razorpay webhook reaches the same point from the
     * other direction: its HMAC over the raw body already proves the payload,
     * so it skips the checkout signature but must not skip the binding checks
     * or produce different rows.
     *
     * <p>Idempotent: a replay (browser callback after the webhook, or Razorpay
     * retrying) answers the same way the first call did.
     */
    @Transactional
    public Map<String, Object> recordPayment(PublicRegistrationRequest registration,
                                             String orderId, String paymentId) {
        if (registration.getRazorpayPaymentId() != null) {
            return paidResponse(registration, true);
        }

        // The order has to be the one opened for this join — a payment for
        // some other order must not mark this one paid.
        if (registration.getRazorpayOrderId() == null
                || !registration.getRazorpayOrderId().equals(orderId)) {
            throw new BadRequestException("This payment does not match the join request.");
        }

        MembershipPlan plan = planFor(registration);
        BigDecimal amount = plan.getBasePrice() != null ? plan.getBasePrice() : BigDecimal.ZERO;

        Payment payment = paymentRepository.save(Payment.builder()
                .member(null) // attached to the member when the owner approves
                .registrationId(registration.getId())
                .amount(amount)
                .paymentMethod(Payment.PaymentMethod.RAZORPAY)
                .paymentStatus(Payment.PaymentStatus.COMPLETED)
                .transactionId(paymentId)
                .paymentDate(LocalDate.now())
                .notes("Paid online for join request " + registration.getId())
                .recordedBy("RAZORPAY")
                .gym(registration.getGym())
                .build());

        registration.setRazorpayPaymentId(paymentId);
        registrationRepository.save(registration);

        log.info("Registration {} paid online: order {} payment {} (payment {})",
                registration.getId(), orderId, paymentId, payment.getId());

        return paidResponse(registration, false);
    }

    private Map<String, Object> paidResponse(PublicRegistrationRequest registration, boolean alreadyPaid) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("registrationId", registration.getId());
        out.put("status", registration.getStatus().name());
        out.put("alreadyPaid", alreadyPaid);
        out.put("message", "Payment received. The gym will confirm your membership shortly.");
        return out;
    }

    private PublicRegistrationRequest loadRegistration(UUID id) {
        return registrationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PublicRegistrationRequest", "id", id));
    }

    private static void requirePending(PublicRegistrationRequest registration) {
        if (registration.getStatus() != PublicRegistrationRequest.RegistrationStatus.PENDING) {
            throw new BadRequestException("This join request has already been processed.");
        }
    }

    private MembershipPlan planFor(PublicRegistrationRequest registration) {
        if (registration.getSelectedPlanId() == null) {
            throw new BadRequestException("No plan was chosen on this join request.");
        }
        return planRepository.findById(registration.getSelectedPlanId())
                .orElseThrow(() -> new BadRequestException("The selected plan no longer exists."));
    }

    private String settingsKeyId(PublicRegistrationRequest registration) {
        // Only the public key ID is handed to the browser; the secret is used
        // server-side for the order and the signature check.
        return checkout.keyId(registration.getGym() != null ? registration.getGym().getId() : null);
    }
}
