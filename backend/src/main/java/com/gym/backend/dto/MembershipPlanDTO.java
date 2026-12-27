package com.gym.backend.dto;

import com.gym.backend.entity.MembershipPlan;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@Builder
public class MembershipPlanDTO {
    private UUID id;
    private String name;
    private Integer durationMonths;
    private BigDecimal basePrice;
    private Boolean isActive;
    private Boolean isDefault;

    public static MembershipPlanDTO fromEntity(MembershipPlan plan) {
        return MembershipPlanDTO.builder()
                .id(plan.getId())
                .name(plan.getName())
                .durationMonths(plan.getDurationMonths())
                .basePrice(plan.getBasePrice())
                .isActive(plan.getIsActive())
                .build();
    }
}