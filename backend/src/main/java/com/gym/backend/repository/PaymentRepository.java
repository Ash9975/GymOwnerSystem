package com.gym.backend.repository;

import com.gym.backend.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByTransactionId(String transactionId);

    /** The payment already taken for a join request, if any. */
    Optional<Payment> findByRegistrationId(UUID registrationId);

    /** Dashboard strip: what came in most recently. */
    List<Payment> findTop5ByGymIdOrderByCreatedAtDesc(UUID gymId);

    List<Payment> findByMemberId(UUID memberId);

    List<Payment> findByGymId(UUID gymId);

    @Query("SELECT p FROM Payment p WHERE p.gym.id = :gymId AND p.paymentDate >= :startDate AND p.paymentDate <= :endDate ORDER BY p.paymentDate DESC")
    List<Payment> findByGymIdAndDateRange(@Param("gymId") UUID gymId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("SELECT p FROM Payment p WHERE p.gym.id = :gymId AND p.paymentStatus = 'PENDING'")
    List<Payment> findPendingPayments(@Param("gymId") UUID gymId);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.gym.id = :gymId AND p.paymentStatus = 'COMPLETED' AND p.createdAt >= :startDate AND p.createdAt <= :endDate")
    BigDecimal sumCompletedPaymentsByDateRange(@Param("gymId") UUID gymId, @Param("startDate") LocalDateTime startDate, @Param("endDate") LocalDateTime endDate);

    long countByGymIdAndPaymentStatus(UUID gymId, Payment.PaymentStatus status);
}