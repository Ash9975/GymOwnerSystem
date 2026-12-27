package com.gym.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "public_registration_requests")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PublicRegistrationRequest {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;

    @Column
    private String email;

    @Column(name = "selected_plan_id")
    private UUID selectedPlanId;

    @Column(name = "qr_code_token")
    private String qrCodeToken;

    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    private RegistrationStatus status = RegistrationStatus.PENDING;

    @Column(name = "notes")
    private String notes;

    @Column(name = "ip_address")
    private String ipAddress;

    /**
     * How the member said they would pay, captured on the QR landing page.
     * Stored as a string rather than an enum so an unknown value from an older
     * client can't blow up a read of the whole table.
     */
    @Column(name = "payment_method")
    private String paymentMethod;

    /**
     * The member this request became once approved. Null while pending — and
     * still null after approval if the member already existed, in which case
     * this is the row we linked to rather than created.
     */
    @ManyToOne
    @JoinColumn(name = "member_id")
    private Member member;

    /**
     * Razorpay's order id for a join paid online. Kept so the signature check
     * can be bound to this request rather than to whatever order the caller
     * claims it was.
     */
    @Column(name = "razorpay_order_id")
    private String razorpayOrderId;

    /** Razorpay's payment id, set only after the signature has been verified. */
    @Column(name = "razorpay_payment_id")
    private String razorpayPaymentId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "activated_at")
    private LocalDateTime activatedAt;

    @ManyToOne
    @JoinColumn(name = "gym_id")
    private Gym gym;

    public enum RegistrationStatus {
        PENDING, ACTIVATED, REJECTED, EXPIRED
    }
}