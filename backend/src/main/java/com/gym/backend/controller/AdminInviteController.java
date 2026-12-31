package com.gym.backend.controller;

import com.gym.backend.dto.CreateInviteRequest;
import com.gym.backend.dto.InviteCreatedDTO;
import com.gym.backend.dto.InviteDTO;
import com.gym.backend.security.UserDetailsImpl;
import com.gym.backend.service.OwnerInviteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Who gets an account on this deployment: create, list, revoke. Platform
 * admin only, and password sessions only — a PIN unlock is a dashboard
 * glance, not a right to hand out logins, so a PIN token is refused here
 * with the same 403 a non-admin owner gets.
 *
 * <p>Not under /api/public: SecurityConfig's {@code anyRequest()
 * authenticated} covers it, and the two guards below decide the rest.
 */
@RestController
@RequestMapping("/api/admin/invites")
@RequiredArgsConstructor
@Slf4j
public class AdminInviteController {

    private final OwnerInviteService inviteService;

    @PostMapping
    public ResponseEntity<InviteCreatedDTO> create(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @Valid @RequestBody CreateInviteRequest request) {

        requireAdmin(userDetails);
        return ResponseEntity.ok(inviteService.create(request, userDetails));
    }

    @GetMapping
    public ResponseEntity<List<InviteDTO>> list(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {

        requireAdmin(userDetails);
        return ResponseEntity.ok(inviteService.list());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> revoke(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @PathVariable("id") UUID id) {

        requireAdmin(userDetails);
        inviteService.revoke(id, userDetails);
        return ResponseEntity.noContent().build();
    }

    /** Password session first, so a PIN token is refused for being a PIN token. */
    private void requireAdmin(UserDetailsImpl userDetails) {
        userDetails.requirePasswordSession();
        userDetails.requirePlatformAdmin();
    }
}
