package com.gym.backend.controller;

import com.gym.backend.dto.DashboardStatsDTO;
import com.gym.backend.service.DashboardService;
import com.gym.backend.security.UserDetailsImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/stats")
    public DashboardStatsDTO getDashboardStats(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        return dashboardService.getDashboardStats(userDetails.getGymId());
    }
}