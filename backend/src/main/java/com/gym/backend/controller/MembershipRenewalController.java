package com.gym.backend.controller;

import com.gym.backend.dto.RenewMembershipRequest;
import com.gym.backend.dto.RenewMembershipResponse;
import com.gym.backend.security.UserDetailsImpl;
import com.gym.backend.service.MembershipRenewalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/members/{id}/renew — the owner taps "paid", the membership
 * extends and the member's confirmation goes out on WhatsApp.
 */
@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MembershipRenewalController {

    private final MembershipRenewalService renewalService;

    @PostMapping("/{id}/renew")
    public ResponseEntity<RenewMembershipResponse> renew(
            @PathVariable java.util.UUID id,
            @Valid @RequestBody RenewMembershipRequest request,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {

        // Path id wins over any id in the body — one source of truth, so a
        // stale form can't renew a different member than the URL names.
        request.setMemberId(id);

        return ResponseEntity.ok(
                renewalService.renew(request, userDetails.getGymId(), userDetails.getId()));
    }
}
