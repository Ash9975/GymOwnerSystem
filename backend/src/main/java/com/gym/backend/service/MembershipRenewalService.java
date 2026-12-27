package com.gym.backend.service;

import com.gym.backend.dto.RenewMembershipRequest;
import com.gym.backend.dto.RenewMembershipResponse;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Membership;
import com.gym.backend.entity.Payment;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.integration.whatsapp.WhatsAppService;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.MembershipRepository;
import com.gym.backend.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The renewal half of the loop: owner takes the money, hits "paid", the
 * membership rolls forward and the member gets their confirmation on WhatsApp.
 *
 * <p>Extending from the later of today or the current expiry matters. Renewing
 * three days early and counting those three days as lost is how a gym quietly
 * gives away membership; renewing late and backdating is how a member gets
 * billed for a gap they never had. Starting from max(today, expiry) handles
 * both.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class MembershipRenewalService {

    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final PaymentRepository paymentRepository;
    private final WhatsAppService whatsAppService;

    public RenewMembershipResponse renew(RenewMembershipRequest request, UUID gymId, UUID ownerId) {
        Member member = memberRepository.findById(request.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("Member", "id", request.getMemberId()));

        if (member.getGym() == null || !member.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this member");
        }

        var plan = member.getPlan();
        if (plan == null) {
            throw new IllegalStateException("Member has no membership plan assigned");
        }

        LocalDate today = LocalDate.now();
        LocalDate currentExpiry = member.getMembershipExpiryDate();

        // Roll forward from whichever is later — never eat into time already paid for.
        LocalDate base = currentExpiry != null && currentExpiry.isAfter(today)
                ? currentExpiry
                : today;

        LocalDate newExpiry = base.plusMonths(plan.getDurationMonths());
        BigDecimal amount = request.getAmount() != null
                ? request.getAmount()
                : (plan.getBasePrice() != null ? plan.getBasePrice() : BigDecimal.ZERO);

        // Record the payment first so the confirmation quote and the ledger agree.
        Payment payment = paymentRepository.save(Payment.builder()
                .member(member)
                .amount(amount)
                .paymentMethod(parseMethod(request.getPaymentMethod()))
                .paymentStatus(Payment.PaymentStatus.COMPLETED)
                .paymentDate(today)
                .notes(request.getNotes())
                .recordedBy(ownerId != null ? ownerId.toString() : "SYSTEM")
                .gym(member.getGym())
                .build());

        // Close the running membership and open the next cycle.
        membershipRepository.findFirstByMemberIdAndStatusOrderByExpiryDateDesc(
                        member.getId(), Membership.MembershipStatus.ACTIVE)
                .ifPresent(m -> {
                    m.setStatus(Membership.MembershipStatus.EXPIRED);
                    m.setExpiryDate(today);
                    membershipRepository.save(m);
                });

        membershipRepository.save(Membership.builder()
                .member(member)
                .plan(plan)
                .startDate(base)
                .expiryDate(newExpiry)
                .amount(amount)
                .status(Membership.MembershipStatus.ACTIVE)
                .renewalCount(nextRenewalCount(member.getId()))
                .gym(member.getGym())
                .build());

        // Flip the member back to active — this is the "continue the membership" step.
        member.setMembershipStartDate(base);
        member.setMembershipExpiryDate(newExpiry);
        member.setMembershipAmount(amount);
        member.setPaymentStatus(Member.PaymentStatus.ACTIVE);
        member.setIsActive(true);
        memberRepository.save(member);

        // Tell the member they're paid up. Best-effort: the renewal itself must
        // not fail because WhatsApp did.
        var method = parseMethod(request.getPaymentMethod());
        var logEntry = sendConfirmation(member, amount, method);

        log.info("Member {} renewed to {} (payment {})", member.getId(), newExpiry, payment.getId());

        return RenewMembershipResponse.builder()
                .memberId(member.getId())
                .newExpiryDate(newExpiry)
                .amount(amount)
                .paymentId(payment.getId())
                .whatsappStatus(logEntry != null ? logEntry.getStatus().name() : "SKIPPED")
                .message("Membership extended to " + newExpiry + ". Confirmation "
                        + (logEntry != null && logEntry.getStatus() == com.gym.backend.entity.WhatsAppMessageLog.MessageStatus.SENT
                        ? "sent on WhatsApp." : "queued — see the message log."))
                .build();
    }

    private com.gym.backend.entity.WhatsAppMessageLog sendConfirmation(
            Member member, BigDecimal amount, Payment.PaymentMethod method) {
        try {
            return whatsAppService.sendPaymentConfirmation(
                    member, amount, method != null ? method.name() : "CASH");
        } catch (Exception e) {
            log.warn("Renewal confirmation failed for {}: {}", member.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * The request carries the method as a string so the JSON stays forgiving.
     * Anything unrecognised falls back to CASH rather than rejecting the whole
     * renewal — a typo in the method must not block taking the money.
     */
    private static Payment.PaymentMethod parseMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return Payment.PaymentMethod.CASH;
        }
        try {
            return Payment.PaymentMethod.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return Payment.PaymentMethod.CASH;
        }
    }

    private int nextRenewalCount(UUID memberId) {
        return (int) membershipRepository.countByMemberId(memberId);
    }
}
