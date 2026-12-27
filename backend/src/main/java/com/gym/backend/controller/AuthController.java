package com.gym.backend.controller;

import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.ChangePasswordRequest;
import com.gym.backend.dto.LoginRequest;
import com.gym.backend.service.OwnerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
     */
    @PutMapping("/change-password")
    public ResponseEntity<Void> changePassword(@RequestHeader("Authorization") String authHeader,
                                               @Valid @RequestBody ChangePasswordRequest request) {
        String token = authHeader.substring(7);
        ownerService.changePassword(ownerService.getOwnerIdFromToken(token), request);
        return ResponseEntity.ok().build();
    }
}