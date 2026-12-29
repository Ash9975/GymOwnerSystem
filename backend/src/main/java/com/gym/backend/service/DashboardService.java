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
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private final MemberRepository memberRepository;
    private final PaymentRepository paymentRepository;
    private final ReminderRepository reminderRepository;

    public DashboardStatsDTO getDashboardStats(UUID gymId) {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfMonth = YearMonth.now().atDay(1).atStartOfDay();
        LocalDateTime endOfMonth = YearMonth.now().atEndOfMonth().atTime(LocalTime.MAX);

        Long totalActiveMembers = memberRepository.countActiveMembers(gymId, today);
        Long membersWithPendingFees = (long) memberRepository.findPendingPayments(gymId).size();

        BigDecimal totalPendingAmount = memberRepository.findPendingPayments(gymId).stream()
                .map(m -> m.getMembershipAmount() != null ? m.getMembershipAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Long newMembers = memberRepository.countNewMembersThisMonth(gymId, startOfMonth);
        BigDecimal monthlyRevenue = paymentRepository.sumCompletedPaymentsByDateRange(gymId, startOfMonth, endOfMonth);
        BigDecimal todayRevenue = paymentRepository.sumCompletedPaymentsByDateRange(
                gymId, today.atStartOfDay(), today.atTime(LocalTime.MAX));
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