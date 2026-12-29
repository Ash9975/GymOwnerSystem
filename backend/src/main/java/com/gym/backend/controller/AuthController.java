package com.gym.backend.controller;

import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.ChangePasswordRequest;
import com.gym.backend.dto.LoginRequest;
import com.gym.backend.dto.PinLoginRequest;
import com.gym.backend.dto.PinSetRequest;
import com.gym.backend.security.UserDetailsImpl;
import com.gym.backend.service.OwnerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final OwnerService ownerService;

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = ownerService.authenticate(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<AuthResponse> getCurrentOwner(@RequestHeader("Authorization") String authHeader) {
        String token = authHeader.substring(7);
        AuthResponse response = ownerService.getCurrentOwner(ownerService.getOwnerIdFromToken(token));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader("Authorization") String authHeader) {
        String token = authHeader.substring(7);
        ownerService.logout(ownerService.getOwnerIdFromToken(token));
        return ResponseEntity.ok().build();
    }

    /**
     * Changes the owner's password. Requires a valid JWT (authenticated) and the
     * current password - there is no public or unauthenticated password reset.
     * A PIN session may not: re-keying the account needs the password.
     */
    @PutMapping("/change-password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal UserDetailsImpl userDetails,
                                               @Valid @RequestBody ChangePasswordRequest request) {
        userDetails.requirePasswordSession();
        ownerService.changePassword(userDetails.getId(), request);
        return ResponseEntity.ok().build();
    }

    /**
     * Quick PIN sign-in for the dashboard — no keyboard, no password manager.
     * Deliberately unauthenticated (that is the point of signing in): the
     * email identifies the owner, the PIN is verified against that owner
     * only, and wrong attempts lock that owner's PIN sign-in (5 in 10
     * minutes, persisted on the owner row so a restart cannot clear it).
     */
    @PostMapping("/pin/login")
    public ResponseEntity<AuthResponse> pinLogin(@Valid @RequestBody PinLoginRequest request) {
        return ResponseEntity.ok(ownerService.loginWithPin(request));
    }

    /** Whether a PIN exists yet — the Settings screen shows "Choose" vs "Change". */
    @GetMapping("/pin")
    public ResponseEntity<Map<String, Boolean>> pinStatus(@RequestHeader("Authorization") String authHeader) {
        String token = authHeader.substring(7);
        return ResponseEntity.ok(Map.of(
                "configured", ownerService.hasPin(ownerService.getOwnerIdFromToken(token))));
    }

    /**
     * Sets or changes the dashboard PIN. Requires a valid JWT; changing an
     * existing PIN also requires the current PIN.
     */
    @PutMapping("/pin")
    public ResponseEntity<Void> setPin(@RequestHeader("Authorization") String authHeader,
                                       @Valid @RequestBody PinSetRequest request) {
        String token = authHeader.substring(7);
        ownerService.setPin(ownerService.getOwnerIdFromToken(token), request);
        return ResponseEntity.ok().build();
    }
}