package com.gym.backend.service;

import com.gym.backend.dto.DashboardStatsDTO;
import com.gym.backend.dto.PaymentDTO;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.repository.ReminderRepository;
import com.gym.backend.util.GymTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * The owner's headline numbers, all for one gym.
 *
 * <p>"Today" and "this month" are the gym's calendar day and month
 * (see {@link GymTime}), rendered onto the JVM's clock because that is the
 * clock {@code payment.createdAt} is written in. The WhatsApp command desk
 * reads the same helpers, so `report` in the chat and the dashboard tile
 * cannot drift apart.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final ReminderRepository reminderRepository;
    private final GymRepository gymRepository;

    /** The gym's today, in its own zone. */
    public LocalDate today(UUID gymId) {
        return GymTime.today(gymRepository.findById(gymId).orElse(null));
    }

    /**
     * The gym's today as JVM-clock bounds, [start, end] inclusive — what
     * {@code sumCompletedPaymentsByDateRange} compares {@code createdAt}
     * against. An IST day anchored at IST midnight and then rendered here,
     * so a JVM running in UTC still lands on the IST day.
     */
    public LocalDateTime[] dayRange(UUID gymId) {
        ZoneId zone = gymZone(gymId);
        LocalDate today = LocalDate.now(zone);
        return new LocalDateTime[]{
                LocalDateTime.ofInstant(today.atStartOfDay(zone).toInstant(), ZoneId.systemDefault()),
                LocalDateTime.ofInstant(today.atTime(LocalTime.MAX).atZone(zone).toInstant(), ZoneId.systemDefault())
        };
    }

    /** The gym's calendar month as JVM-clock bounds, [start, end] inclusive. */
    public LocalDateTime[] monthRange(UUID gymId) {
        ZoneId zone = gymZone(gymId);
        LocalDate today = LocalDate.now(zone);
        LocalDate first = today.withDayOfMonth(1);
        LocalDate last = today.withDayOfMonth(today.lengthOfMonth());
        return new LocalDateTime[]{
                LocalDateTime.ofInstant(first.atStartOfDay(zone).toInstant(), ZoneId.systemDefault()),
                LocalDateTime.ofInstant(last.atTime(LocalTime.MAX).atZone(zone).toInstant(), ZoneId.systemDefault())
        };
    }

    private ZoneId gymZone(UUID gymId) {
        return GymTime.zone(gymRepository.findById(gymId).orElse(null));
    }

    public DashboardStatsDTO getDashboardStats(UUID gymId) {
        LocalDate today = today(gymId);
        LocalDateTime[] month = monthRange(gymId);
        LocalDateTime startOfMonth = month[0];
        LocalDateTime endOfMonth = month[1];

        Long totalActiveMembers = memberRepository.countActiveMembers(gymId, today);
        Long membersWithPendingFees = (long) memberRepository.findPendingPayments(gymId).size();

        BigDecimal totalPendingAmount = memberRepository.findPendingPayments(gymId).stream()
                .map(m -> m.getMembershipAmount() != null ? m.getMembershipAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Long newMembers = memberRepository.countNewMembersThisMonth(gymId, startOfMonth);
        BigDecimal monthlyRevenue = paymentRepository.sumCompletedPaymentsByDateRange(gymId, startOfMonth, endOfMonth);

        // Full gym calendar day for "today's collection".
        LocalDateTime[] day = dayRange(gymId);
        BigDecimal todayRevenue = paymentRepository.sumCompletedPaymentsByDateRange(gymId, day[0], day[1]);

        // Expiring window: membership_expiry_date from today through
        // today + 7 days, both inclusive (an 8-date window), active rows only.
        Long expiringThisWeek = (long) memberRepository
                .findExpiringSoon(gymId, today, today.plusDays(7)).size();

        List<PaymentDTO> recentPayments = paymentRepository
                .findTop5ByGymIdOrderByCreatedAtDesc(gymId)
                .stream()
                .map(PaymentDTO::fromEntity)
                .toList();

        return DashboardStatsDTO.builder()
                .totalActiveMembers(totalActiveMembers)
                .membersWithPendingFees(membersWithPendingFees)
                .totalPendingAmount(totalPendingAmount)
                .newMembers(newMembers)
                .monthlyRevenue(monthlyRevenue != null ? monthlyRevenue : BigDecimal.ZERO)
                .todayRevenue(todayRevenue != null ? todayRevenue : BigDecimal.ZERO)
                .expiringThisWeek(expiringThisWeek)
                .recentPayments(recentPayments)
                .build();
    }
}
