package com.gym.backend.dto;

import com.gym.backend.entity.Payment;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
public class PaymentDTO {
    private UUID id;
    private UUID memberId;
    private String memberName;
    private UUID membershipId;
    private BigDecimal amount;
    private Payment.PaymentMethod paymentMethod;
    private Payment.PaymentStatus paymentStatus;
    private String transactionId;
    private LocalDate paymentDate;
    private String receiptUrl;
    private String notes;
    private String recordedBy;
    private LocalDate createdAt;

    public static PaymentDTO fromEntity(Payment payment) {
        return PaymentDTO.builder()
                .id(payment.getId())
                .memberId(payment.getMember() != null ? payment.getMember().getId() : null)
                .memberName(payment.getMember() != null ? payment.getMember().getFullName() : null)
                .membershipId(payment.getMembership() != null ? payment.getMembership().getId() : null)
                .amount(payment.getAmount())
                .paymentMethod(payment.getPaymentMethod())
                .paymentStatus(payment.getPaymentStatus())
                .transactionId(payment.getTransactionId())
                .paymentDate(payment.getPaymentDate())
                .receiptUrl(payment.getReceiptUrl())
                .notes(payment.getNotes())
                .recordedBy(payment.getRecordedBy())
                .createdAt(payment.getCreatedAt().toLocalDate())
                .build();
    }
}