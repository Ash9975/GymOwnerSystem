package com.gym.backend.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class DashboardStatsDTO {
    private Long totalActiveMembers;
    private Long membersWithPendingFees;
    private BigDecimal totalPendingAmount;
    private Long newMembers;
    private BigDecimal monthlyRevenue;
    private Long expiredMemberships;

    /**
     * The last few payments, newest first — so a join that was just paid for
     * online shows up on the dashboard without the owner having to go looking
     * for it on the Payments screen.
     */
    private List<PaymentDTO> recentPayments;
}
