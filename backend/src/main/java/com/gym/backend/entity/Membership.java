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
@Table(name = "memberships", indexes = {
    @Index(name = "idx_memberships_member_id", columnList = "member_id"),
    @Index(name = "idx_memberships_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Membership {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne
    @JoinColumn(name = "plan_id", nullable = false)
    private MembershipPlan plan;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    private MembershipStatus status = MembershipStatus.ACTIVE;

    @Column(name = "renewal_count")
    private Integer renewalCount = 0;

    @Column(name = "previous_membership_id")
    private UUID previousMembershipId;

    @ManyToOne
    @JoinColumn(name = "gym_id")
    private Gym gym;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum MembershipStatus {
        ACTIVE, EXPIRED, PENDING_PAYMENT, SUSPENDED
    }

    public boolean isExpiringSoon(int daysBeforeExpiry) {
        LocalDate thresholdDate = LocalDate.now().plusDays(daysBeforeExpiry);
        return !expiryDate.isBefore(LocalDate.now()) && expiryDate.isBefore(thresholdDate);
    }
}