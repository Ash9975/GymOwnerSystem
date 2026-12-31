package com.gym.backend.service;

import com.gym.backend.dto.CreatePaymentRequest;
import com.gym.backend.dto.PaymentDTO;
import com.gym.backend.entity.Member;
import com.gym.backend.entity.Membership;
import com.gym.backend.entity.Payment;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.MembershipRepository;
import com.gym.backend.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;

    public PaymentDTO createPayment(CreatePaymentRequest request, UUID gymId, UUID ownerId) {
        // Validate member exists
        Member member = memberRepository.findById(request.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("Member", "id", request.getMemberId()));

        // Validate gym ownership
        if (!member.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this member");
        }

        // payments.transaction_id is unique by migration V8. Rejecting a
        // repeat here turns an opaque 500 from the database into a sentence
        // the owner can act on.
        if (request.getTransactionId() != null && !request.getTransactionId().isBlank()
                && paymentRepository.findByTransactionId(request.getTransactionId()).isPresent()) {
            throw new com.gym.backend.exception.BadRequestException(
                    "A payment with transaction id '" + request.getTransactionId() + "' already exists.");
        }

        // Create payment record
        Payment payment = Payment.builder()
                .member(member)
                .amount(request.getAmount())
                .paymentMethod(Payment.PaymentMethod.valueOf(request.getPaymentMethod().name()))
                .paymentStatus(Payment.PaymentStatus.PENDING)
                .transactionId(request.getTransactionId())
                .paymentDate(LocalDate.now())
                .notes(request.getNotes())
                .recordedBy(ownerId != null ? ownerId.toString() : "SYSTEM")
                .gym(member.getGym())
                .build();

        // Flushed, not just saved: createdAt is a @CreationTimestamp that
        // Hibernate fills in when it builds the INSERT, and the DTO below
        // reads it. Mapping a row that has not been written yet threw an
        // NPE and turned every cash payment into a 500.
        payment = paymentRepository.saveAndFlush(payment);

        return PaymentDTO.fromEntity(payment);
    }

    public Page<PaymentDTO> getPayments(UUID gymId, Pageable pageable) {
        List<Payment> payments = paymentRepository.findByGymId(gymId);
        return new PageImpl<>(payments, pageable, payments.size()).map(PaymentDTO::fromEntity);
    }

    public PaymentDTO getPaymentById(UUID id, UUID gymId) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", id));

        if (!payment.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this payment");
        }

        return PaymentDTO.fromEntity(payment);
    }

    public PaymentDTO updatePaymentStatus(UUID id, Payment.PaymentStatus status, UUID gymId) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", id));

        if (!payment.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this payment");
        }

        payment.setPaymentStatus(status);

        if (status == Payment.PaymentStatus.COMPLETED) {
            // A payment recorded before the owner approved the join has no
            // member yet — there is nothing to update until one is attached.
            Member member = payment.getMember();
            if (member == null) {
                return PaymentDTO.fromEntity(payment);
            }

            // Update member's payment status
            member.setPaymentStatus(Member.PaymentStatus.ACTIVE);
            memberRepository.save(member);

            // Update or create successful membership
            if (payment.getMembership() == null) {
                // Create a new successful membership
                BigDecimal membershipAmount = payment.getAmount() != null && payment.getAmount().signum() != 0
                        ? payment.getAmount()
                        : (member.getMembershipAmount() != null ? member.getMembershipAmount() : BigDecimal.ZERO);
                Membership membership = Membership.builder()
                        .member(member)
                        .plan(member.getPlan())
                        .startDate(LocalDate.now())
                        .expiryDate(LocalDate.now().plusMonths(member.getPlan().getDurationMonths()))
                        .amount(membershipAmount)
                        .status(Membership.MembershipStatus.ACTIVE)
                        .gym(member.getGym())
                        .build();
                membershipRepository.save(membership);
            }
        }

        return PaymentDTO.fromEntity(payment);
    }

    public void deletePayment(UUID id, UUID gymId) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", id));

        if (!payment.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this payment");
        }

        paymentRepository.delete(payment);
    }
}