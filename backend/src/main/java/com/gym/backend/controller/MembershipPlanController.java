package com.gym.backend.controller;

import com.gym.backend.dto.MembershipPlanDTO;
import com.gym.backend.service.MembershipPlanService;
import com.gym.backend.security.UserDetailsImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/plans")
@RequiredArgsConstructor
public class MembershipPlanController {

    private final MembershipPlanService planService;

    @PostMapping
    public ResponseEntity<MembershipPlanDTO> createPlan(
            @Valid @RequestBody MembershipPlanDTO request,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        MembershipPlanDTO plan = planService.createPlan(request, userDetails.getGymId());
        return ResponseEntity.ok(plan);
    }

    @GetMapping
    public ResponseEntity<List<MembershipPlanDTO>> getAllPlans(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        List<MembershipPlanDTO> plans = planService.getAllPlans(userDetails.getGymId());
        return ResponseEntity.ok(plans);
    }

    @GetMapping("/{id}")
    public ResponseEntity<MembershipPlanDTO> getPlan(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        MembershipPlanDTO plan = planService.getPlanById(id, userDetails.getGymId());
        return ResponseEntity.ok(plan);
    }

    @PutMapping("/{id}")
    public ResponseEntity<MembershipPlanDTO> updatePlan(
            @PathVariable UUID id,
            @Valid @RequestBody MembershipPlanDTO request,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        MembershipPlanDTO plan = planService.updatePlan(id, request, userDetails.getGymId());
        return ResponseEntity.ok(plan);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePlan(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        planService.deletePlan(id, userDetails.getGymId());
        return ResponseEntity.noContent().build();
    }
}