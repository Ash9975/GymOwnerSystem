package com.gym.backend.service;

import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.ChangePasswordRequest;
import com.gym.backend.dto.LoginRequest;
import com.gym.backend.entity.Owner;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.OwnerRepository;
import com.gym.backend.security.JwtTokenProvider;
import com.gym.backend.security.UserDetailsImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OwnerService {

    private final OwnerRepository ownerRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;
    private final PasswordEncoder passwordEncoder;

    public AuthResponse authenticate(LoginRequest loginRequest) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginRequest.getEmail(), loginRequest.getPassword())
        );

        UUID ownerId = ((UserDetailsImpl) authentication.getPrincipal()).getId();

        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Owner", "id", ownerId));

        String token = jwtTokenProvider.createToken(ownerId);

        return AuthResponse.builder()
                .token(token)
                .ownerId(owner.getId())
                .name(owner.getName())
                .email(owner.getEmail())
                .phoneNumber(owner.getPhoneNumber())
                .expiresAt(System.currentTimeMillis() + 86400000L)
                .build();
    }

    public boolean isTokenValid(String token) {
        return jwtTokenProvider.validateToken(token);
    }

    public UUID getOwnerIdFromToken(String token) {
        return jwtTokenProvider.getOwnerIdFromToken(token);
    }

    public AuthResponse getCurrentOwner(UUID ownerId) {
        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Owner", "id", ownerId));

        return AuthResponse.builder()
                .ownerId(owner.getId())
                .name(owner.getName())
                .email(owner.getEmail())
                .phoneNumber(owner.getPhoneNumber())
                .build();
    }

    public void logout(UUID ownerId) {
        log.info("Owner {} logged out", ownerId);
    }

    /**
     * Changes the single owner's password. Requires the current password for verification.
     * The new password is stored only as a BCrypt hash.
     */
    public void changePassword(UUID ownerId, ChangePasswordRequest request) {
        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Owner", "id", ownerId));

        if (!passwordEncoder.matches(request.getCurrentPassword(), owner.getPassword())) {
            throw new BadRequestException("Current password is incorrect");
        }
        if (request.getNewPassword().equals(request.getCurrentPassword())) {
            throw new BadRequestException("New password must be different from the current password");
        }

        owner.setPassword(passwordEncoder.encode(request.getNewPassword()));
        ownerRepository.save(owner);
        log.info("Owner {} changed password", ownerId);
    }
}