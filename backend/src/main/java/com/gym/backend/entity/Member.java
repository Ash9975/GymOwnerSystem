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
@Table(name = "members", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"phone_number", "gym_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Member {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;

    @Column
    private String email;

    @Column(name = "membership_start_date")
    private LocalDate membershipStartDate;

    @Column(name = "membership_expiry_date")
    private LocalDate membershipExpiryDate;

    @Column(name = "membership_amount")
    private BigDecimal membershipAmount;

    @Column(name = "payment_status")
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus = PaymentStatus.PENDING_PAYMENT;

    @Column(name = "notes")
    private String notes;

    @Column(name = "is_active")
    private Boolean isActive = true;

    @Column(name = "registration_source")
    @Enumerated(EnumType.STRING)
    private RegistrationSource registrationSource = RegistrationSource.ONLINE;

    @Column(name = "qr_code")
    private String qrCode;

    /**
     * Unguessable handle for the member's public renewal page, handed out on
     * WhatsApp as /pay/{token}. Generated on first use rather than at
     * creation, so no row has to carry one until something actually links
     * to it.
     */
    @Column(name = "payment_token")
    private String paymentToken;

    /** The Razorpay order currently open for this member's renewal. */
    @Column(name = "razorpay_order_id")
    private String razorpayOrderId;

    @ManyToOne
    @JoinColumn(name = "gym_id")
    private Gym gym;

    @ManyToOne
    @JoinColumn(name = "plan_id")
    private MembershipPlan plan;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum PaymentStatus {
        ACTIVE, EXPIRED, PENDING_PAYMENT, PAID
    }

    public enum RegistrationSource {
        ONLINE, QR_SCAN, OWNER_MANUAL
    }
}