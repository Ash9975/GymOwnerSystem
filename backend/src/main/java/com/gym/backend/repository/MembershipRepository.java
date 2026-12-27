package com.gym.backend.repository;

import com.gym.backend.entity.Membership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    List<Membership> findByMemberId(UUID memberId);

    List<Membership> findByStatusAndExpiryDateBefore(Membership.MembershipStatus status, LocalDate date);

    List<Membership> findByStatusAndExpiryDateBetween(Membership.MembershipStatus status, LocalDate start, LocalDate end);

    @Query("SELECT m FROM Membership m WHERE m.gym.id = :gymId AND m.status = 'ACTIVE' AND m.expiryDate <= :date")
    List<Membership> findActiveExpiringSoon(@Param("gymId") UUID gymId, @Param("date") LocalDate date);

    @Query("SELECT m FROM Membership m WHERE m.gym.id = :gymId AND m.status = 'EXPIRED' AND m.expiryDate < :date")
    List<Membership> findExpiredMemberships(@Param("gymId") UUID gymId, @Param("date") LocalDate date);

    @Query("SELECT SUM(m.amount) FROM Payment m WHERE m.gym.id = :gymId AND m.paymentStatus = 'COMPLETED' AND m.createdAt >= :startDate AND m.createdAt <= :endDate")
    java.math.BigDecimal sumMonthlyRevenue(@Param("gymId") UUID gymId, @Param("startDate") LocalDateTime startDate, @Param("endDate") LocalDateTime endDate);

    Optional<Membership> findTop1ByMemberIdOrderByStartDateDesc(UUID memberId);

    /** The membership currently in force, used when closing a cycle on renewal. */
    Optional<Membership> findFirstByMemberIdAndStatusOrderByExpiryDateDesc(
            UUID memberId, Membership.MembershipStatus status);

    long countByMemberId(UUID memberId);
}