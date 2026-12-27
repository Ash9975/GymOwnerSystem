package com.gym.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "payments", indexes = {
    @Index(name = "idx_payments_member_id", columnList = "member_id"),
    @Index(name = "idx_payments_transaction_id", columnList = "transaction_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment {

    @Id
    @GeneratedValue
    private UUID id;

    /**
     * Null while the join is still only a request: an online payment is
     * recorded the moment Razorpay confirms it, but the member it belongs to
     * is only created when the owner approves. Approval fills this in.
     */
    @ManyToOne
    @JoinColumn(name = "member_id")
    private Member member;

    /**
     * The join request this payment was taken for, so approval can attach the
     * money that already arrived instead of recording the fee twice.
     */
    @Column(name = "registration_id")
    private UUID registrationId;

    @ManyToOne
    @JoinColumn(name = "membership_id")
    private Membership membership;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "payment_method", nullable = false)
    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_status", nullable = false)
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    @Column(name = "transaction_id")
    private String transactionId;

    @Column(name = "payment_date")
    private LocalDate paymentDate;

    @Column(name = "receipt_url")
    private String receiptUrl;

    @Column(name = "notes")
    private String notes;

    @Column(name = "recorded_by")
    private String recordedBy;

    @ManyToOne
    @JoinColumn(name = "gym_id")
    private Gym gym;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum PaymentMethod {
        CASH, RAZORPAY, ONLINE_TRANSFER
    }

    public enum PaymentStatus {
        PENDING, COMPLETED, FAILED, REFUNDED
    }
}