package com.gym.backend.controller;

import com.gym.backend.dto.AcceptInviteRequest;
import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.InvitePreviewDTO;
import com.gym.backend.service.OwnerInviteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * The public half of invite-only onboarding: the page an owner reaches from
 * the link they were sent. SecurityConfig permits {@code /api/public/**},
 * which is why every answer here is deliberately thin — whose invite this is
 * and nothing else — and why an unknown, expired, revoked or already-used
 * token is one identical 400 rather than four different ones.
 */
@RestController
@RequestMapping("/api/public/invites")
@RequiredArgsConstructor
@Slf4j
public class PublicInviteController {

    private final OwnerInviteService inviteService;

    /** Name and gym for the setup page's heading — only for a live token. */
    @GetMapping("/{token}")
    public ResponseEntity<InvitePreviewDTO> preview(@PathVariable("token") String token) {
        return ResponseEntity.ok(inviteService.preview(token));
    }

    /**
     * Choose the password: account active, token consumed, session handed
     * back so the owner lands on the setup checklist already signed in.
     */
    @PostMapping("/{token}/accept")
    public ResponseEntity<AuthResponse> accept(@PathVariable("token") String token,
                                               @Valid @RequestBody AcceptInviteRequest request) {
        log.info("Setup link used for an invite");
        return ResponseEntity.ok(inviteService.accept(token, request));
    }
}
