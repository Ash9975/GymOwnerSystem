package com.gym.backend.service;

import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.ChangePasswordRequest;
import com.gym.backend.dto.LoginRequest;
import com.gym.backend.dto.PinSetRequest;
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
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
@Slf4j
public class OwnerService {

    /**
     * A PIN is four to six digits: small enough that an online attacker
     * would eventually guess it, so wrong attempts are counted and the
     * window closes. Password login has no equivalent lockout because the
     * AuthenticationManager already fails per-account; this is a manual
     * endpoint with no such backstop.
     */
    private static final int PIN_MAX_FAILURES = 5;
    private static final long PIN_WINDOW_MS = 10 * 60_000L;

    private final OwnerRepository ownerRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    private final AtomicInteger pinFailures = new AtomicInteger();
    private volatile long pinWindowStart;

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

    /**
     * Signs the dashboard in with the owner's PIN instead of email + password
     * — a 4–6 digit code typed on the desk tablet, no keyboard required.
     *
     * <p>A PIN is far shorter than a password, so unlike password login
     * (backstopped by the AuthenticationManager's own per-account failure
     * handling) wrong attempts are counted here by hand: five in ten minutes
     * and the endpoint stops answering, which caps an online guesser at five
     * tries per window instead of an unlimited stream.
     */
    public AuthResponse loginWithPin(String pin) {
        long now = System.currentTimeMillis();
        if (now - pinWindowStart > PIN_WINDOW_MS) {
            pinFailures.set(0);
            pinWindowStart = now;
        }
        if (pinFailures.get() >= PIN_MAX_FAILURES) {
            throw new BadRequestException(
                    "Too many wrong PINs. Wait 10 minutes, or sign in with your email and password.");
        }

        // Single-owner system: the dashboard PIN belongs to the one owner
        // account. An owner who has never set a PIN gets a clear message
        // rather than a silent mismatch against a null hash.
        Owner owner = ownerRepository.findAll().stream()
                .filter(o -> o.getPin() != null && !o.getPin().isBlank())
                .findFirst()
                .orElseThrow(() -> new BadRequestException(
                        "No PIN set yet — sign in with your email and password, then choose a PIN in Settings."));

        if (!passwordEncoder.matches(pin, owner.getPin())) {
            int failures = pinFailures.incrementAndGet();
            log.warn("Wrong dashboard PIN (attempt {}/{})", failures, PIN_MAX_FAILURES);
            auditLogService.record("PIN_LOGIN_FAILED", "OWNER", owner.getId(),
                    "Wrong PIN entered", owner.getId().toString());
            throw new BadRequestException("Incorrect PIN.");
        }

        pinFailures.set(0);
        String token = jwtTokenProvider.createToken(owner.getId());
        auditLogService.record("PIN_LOGIN", "OWNER", owner.getId(),
                "Dashboard opened with PIN", owner.getId().toString());
        log.info("Owner {} opened the dashboard with PIN", owner.getId());

        return AuthResponse.builder()
                .token(token)
                .ownerId(owner.getId())
                .name(owner.getName())
                .email(owner.getEmail())
                .phoneNumber(owner.getPhoneNumber())
                .expiresAt(System.currentTimeMillis() + 86400000L)
                .build();
    }

    /** Whether this owner has chosen a dashboard PIN yet. */
    public boolean hasPin(UUID ownerId) {
        return ownerRepository.findById(ownerId)
                .map(o -> o.getPin() != null && !o.getPin().isBlank())
                .orElse(false);
    }

    /**
     * Sets the dashboard PIN. The first PIN is chosen from an open password     * session; changing an existing one requires the current PIN, so a tablet
     * left unlocked cannot quietly re-key the owner out of their own account.
     * The PIN is stored only as a BCrypt hash — never logged, never echoed.
     */
    public void setPin(UUID ownerId, PinSetRequest request) {
        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Owner", "id", ownerId));

        if (owner.getPin() != null && !owner.getPin().isBlank()) {
            if (request.getCurrentPin() == null || request.getCurrentPin().isBlank()) {
                throw new BadRequestException("Current PIN is required to change your PIN");
            }
            if (!passwordEncoder.matches(request.getCurrentPin(), owner.getPin())) {
                auditLogService.record("PIN_CHANGE_FAILED", "OWNER", ownerId,
                        "Wrong current PIN", ownerId.toString());
                throw new BadRequestException("Current PIN is incorrect");
            }
        }
        if (request.getPin().equals(request.getCurrentPin())) {
            throw new BadRequestException("New PIN must be different from the current PIN");
        }

        boolean hadPin = owner.getPin() != null && !owner.getPin().isBlank();
        owner.setPin(passwordEncoder.encode(request.getPin()));
        ownerRepository.save(owner);
        auditLogService.record(hadPin ? "PIN_CHANGED" : "PIN_SET", "OWNER", ownerId,
                "Dashboard PIN updated", ownerId.toString());
        log.info("Owner {} updated dashboard PIN", ownerId);
    }
}