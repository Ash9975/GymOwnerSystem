package com.gym.backend.repository;

import com.gym.backend.entity.Member;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MemberRepository extends JpaRepository<Member, UUID> {

    Optional<Member> findByPhoneNumberAndGymId(String phoneNumber, UUID gymId);

    /** Resolves the /pay/{token} link a member was sent on WhatsApp. */
    Optional<Member> findByPaymentToken(String paymentToken);

    /**
     * Binds an incoming Razorpay webhook to the member whose renewal order it
     * settles. The order id was stored when the checkout was opened.
     */
    Optional<Member> findByRazorpayOrderId(String razorpayOrderId);

    /**
     * Duplicate detection across phone-number formats.
     *
     * <p>New registrations store E.164 ({@code +919876543210}); rows written
     * before that hold bare {@code 9876543210}. Matching on the exact string
     * only would let a re-scanning member create a second row for the same
     * person, so callers pass every spelling via
     * {@link com.gym.backend.util.PhoneNumberUtil#lookupVariants}.
     */
    @Query("SELECT m FROM Member m WHERE m.gym.id = :gymId AND m.phoneNumber IN :phones")
    List<Member> findByGymIdAndPhoneNumberIn(@Param("gymId") UUID gymId,
                                             @Param("phones") Collection<String> phones);

    List<Member> findByGymIdAndIsActiveTrue(UUID gymId);

    @Query("SELECT m FROM Member m WHERE m.gym.id = :gymId AND (m.fullName LIKE CONCAT('%', :search, '%') OR m.phoneNumber LIKE CONCAT('%', :search, '%'))")
    Page<Member> searchMembers(@Param("gymId") UUID gymId, @Param("search") String search, Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.gym.id = :gymId AND m.membershipExpiryDate <= :date AND m.membershipExpiryDate >= :startDate AND m.isActive = true")
    List<Member> findExpiringSoon(@Param("gymId") UUID gymId, @Param("startDate") LocalDate startDate, @Param("date") LocalDate date);

    /**
     * Same window across every gym, for the scheduled sweep.
     *
     * Needed because the query above filters on gym.id — calling it with a null
     * gymId makes JPQL evaluate "gym.id = null", which is never true, so the
     * sweep would silently match nobody and send no alerts at all.
     */
    @Query("SELECT m FROM Member m WHERE m.membershipExpiryDate <= :date AND m.membershipExpiryDate >= :startDate AND m.isActive = true")
    List<Member> findExpiringSoonAllGyms(@Param("startDate") LocalDate startDate, @Param("date") LocalDate date);

    @Query("SELECT m FROM Member m WHERE m.gym.id = :gymId AND m.paymentStatus = 'PENDING_PAYMENT'")
    List<Member> findPendingPayments(@Param("gymId") UUID gymId);

    @Query("SELECT COUNT(m) FROM Member m WHERE m.gym.id = :gymId AND m.isActive = true AND m.membershipExpiryDate > :date")
    long countActiveMembers(@Param("gymId") UUID gymId, @Param("date") LocalDate date);

    @Query("SELECT COUNT(m) FROM Member m WHERE m.gym.id = :gymId AND m.createdAt >= :startDate")
    long countNewMembersThisMonth(@Param("gymId") UUID gymId, @Param("startDate") LocalDateTime startDate);
}