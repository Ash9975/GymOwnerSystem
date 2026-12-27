package com.gym.backend.controller;

import com.gym.backend.dto.ExpiringMemberDTO;
import com.gym.backend.scheduler.ExpiryAlertService;
import com.gym.backend.security.UserDetailsImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Memberships about to lapse, for the owner's dashboard alert banner.
 *
 * Read-only and owner-scoped: the expiry list is the thing that tells the gym
 * who to chase, so it must never leak across gyms.
 */
@RestController
@RequestMapping("/api/members/expiring")
@RequiredArgsConstructor
public class ExpiringMembersController {

    private final ExpiryAlertService expiryAlertService;

    @GetMapping
    public ResponseEntity<List<ExpiringMemberDTO>> getExpiring(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @RequestParam(defaultValue = "7") int days) {

        // Clamp: a huge window would return the whole gym, a negative one
        // would mean nothing useful.
        int window = Math.max(0, Math.min(days, 60));

        // Scoped to this owner's gym — the expiry list names members, so it
        // must never bleed across gyms.
        var gymId = userDetails.getGymId();

        var expiring = expiryAlertService.expiringWithin(gymId, window).stream()
                .map(m -> ExpiringMemberDTO.fromEntity(m, false))
                .toList();

        var expired = expiryAlertService.recentlyExpired(gymId).stream()
                .map(m -> ExpiringMemberDTO.fromEntity(m, true))
                .toList();

        var all = new java.util.ArrayList<ExpiringMemberDTO>();
        all.addAll(expiring);
        all.addAll(expired);
        return ResponseEntity.ok(all);
    }
}
