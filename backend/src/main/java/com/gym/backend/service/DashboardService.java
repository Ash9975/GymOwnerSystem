package com.gym.backend.service;

import com.gym.backend.dto.DashboardStatsDTO;
import com.gym.backend.dto.PaymentDTO;
import com.gym.backend.entity.Member;
import com.gym.backend.repository.MemberRepository;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.repository.ReminderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    /**
     * The gym's calendar day is Asia/Kolkata's — "collected today" and
     * "expiring this week" must not follow whatever zone the JVM happens
     * to run in.
     */
    private static final ZoneId GYM_ZONE = ZoneId.of("Asia/Kolkata");

    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final ReminderRepository reminderRepository;

    public DashboardStatsDTO getDashboardStats(UUID gymId) {
        LocalDate today = LocalDate.now(GYM_ZONE);
        LocalDateTime startOfMonth = YearMonth.now().atDay(1).atStartOfDay();
        LocalDateTime endOfMonth = YearMonth.now().atEndOfMonth().atTime(LocalTime.MAX);

        Long totalActiveMembers = memberRepository.countActiveMembers(gymId, today);
        Long membersWithPendingFees = (long) memberRepository.findPendingPayments(gymId).size();

        BigDecimal totalPendingAmount = memberRepository.findPendingPayments(gymId).stream()
                .map(m -> m.getMembershipAmount() != null ? m.getMembershipAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Long newMembers = memberRepository.countNewMembersThisMonth(gymId, startOfMonth);
        BigDecimal monthlyRevenue = paymentRepository.sumCompletedPaymentsByDateRange(gymId, startOfMonth, endOfMonth);

        // Full Asia/Kolkata calendar day for "today's collection". The
        // boundaries are anchored at IST midnight and then rendered on the
        // JVM's clock, which is the clock payment createdAt values are
        // written in — so a JVM running in UTC still lands on the IST day.
        LocalDateTime dayStart = LocalDateTime.ofInstant(
                today.atStartOfDay(GYM_ZONE).toInstant(), ZoneId.systemDefault());
        LocalDateTime dayEnd = LocalDateTime.ofInstant(
                today.atTime(LocalTime.MAX).atZone(GYM_ZONE).toInstant(), ZoneId.systemDefault());
        BigDecimal todayRevenue = paymentRepository.sumCompletedPaymentsByDateRange(gymId, dayStart, dayEnd);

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