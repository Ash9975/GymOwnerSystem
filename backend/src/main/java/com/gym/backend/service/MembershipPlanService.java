package com.gym.backend.service;

import com.gym.backend.dto.MembershipPlanDTO;
import com.gym.backend.entity.Gym;
import com.gym.backend.entity.MembershipPlan;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.MembershipPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class MembershipPlanService {

    private final MembershipPlanRepository planRepository;
    private final GymRepository gymRepository;

    public MembershipPlanDTO createPlan(MembershipPlanDTO request, UUID gymId) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Gym", "id", gymId));

        MembershipPlan plan = MembershipPlan.builder()
                .name(request.getName())
                .durationMonths(request.getDurationMonths())
                .basePrice(request.getBasePrice())
                .isActive(true)
                .gym(gym)
                .build();

        plan = planRepository.save(plan);
        return MembershipPlanDTO.fromEntity(plan);
    }

    public List<MembershipPlanDTO> getAllPlans(UUID gymId) {
        List<MembershipPlan> plans = planRepository.findByGymId(gymId);
        return plans.stream()
                .map(MembershipPlanDTO::fromEntity)
                .collect(Collectors.toList());
    }

    public MembershipPlanDTO getPlanById(UUID id, UUID gymId) {
        MembershipPlan plan = planRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MembershipPlan", "id", id));

        if (!plan.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this plan");
        }

        return MembershipPlanDTO.fromEntity(plan);
    }

    public MembershipPlanDTO updatePlan(UUID id, MembershipPlanDTO request, UUID gymId) {
        MembershipPlan plan = planRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MembershipPlan", "id", id));

        if (!plan.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this plan");
        }

        plan.setName(request.getName());
        plan.setDurationMonths(request.getDurationMonths());
        plan.setBasePrice(request.getBasePrice());
        plan.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        return MembershipPlanDTO.fromEntity(plan);
    }

    public void deletePlan(UUID id, UUID gymId) {
        MembershipPlan plan = planRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MembershipPlan", "id", id));

        if (!plan.getGym().getId().equals(gymId)) {
            throw new SecurityException("Access denied to this plan");
        }

        plan.setIsActive(false);
    }
}