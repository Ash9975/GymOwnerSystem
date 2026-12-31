package com.gym.backend.service;

import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.ChangePasswordRequest;
import com.gym.backend.dto.LoginRequest;
import com.gym.backend.dto.PinLoginRequest;
import com.gym.backend.dto.PinSetRequest;
import com.gym.backend.entity.Owner;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.MembershipPlanRepository;
import com.gym.backend.repository.OwnerRepository;
import com.gym.backend.security.JwtTokenProvider;
import com.gym.backend.security.UserDetailsImpl;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OwnerService {

    /**
     * A PIN is four to six digits: small enough that an online attacker
     * would eventually guess it, so wrong attempts are counted per owner
     * and the window closes. The count and the lock-until timestamp live
     * on the owner row (migration V9), so a backend restart cannot clear a
     * lock that is still in force, and one owner's lockout never touches
     * another owner or the password login — that path is backstopped by
     * the AuthenticationManager and is deliberately unaffected.
     */
    private static final int PIN_MAX_FAILURES = 5;
    private static final int PIN_LOCK_MINUTES = 10;

    /** Lockout clock: Asia/Kolkata on both write and read, never the server's default zone. */
    private static final ZoneId GYM_ZONE = ZoneId.of("Asia/Kolkata");

    /**
     * The single answer for "unknown email", "owner has no PIN" and
     * "wrong PIN": identical wording, so the response never says which
     * case it was.
     */
    private static final String PIN_GENERIC_ERROR = "Incorrect email or PIN.";
    private static final String PIN_LOCKED_ERROR =
            "Too many wrong PINs. Wait 10 minutes, or sign in with your email and password.";

    private final OwnerRepository ownerRepository;
    private final MembershipPlanRepository planRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    /** A real BCrypt hash of a random value: the unknown-email path compares against it so its timing matches a wrong PIN. */
    private String dummyPinHash;

    @PostConstruct
    void initDummyPinHash() {
        this.dummyPinHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public AuthResponse authenticate(LoginRequest loginRequest) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginRequest.getEmail(), loginRequest.getPassword())
        );

        UUID ownerId = ((UserDetailsImpl) authentication.getPrincipal()).getId();

        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Owner", "id", ownerId));

        // Invite-only onboarding: an invited account has a password nobody
        // knows, and this gate says so explicitly even if the hash somehow
        // leaked — the account stays shut until the setup link is used.
        if (owner.getAccountStatus() == Owner.AccountStatus.INVITED) {
            throw new BadRequestException(
                    "This account has not been set up yet. Open the one-time setup link you were sent "
                            + "to choose a password.");
        }

        // Proving the password also clears that owner's PIN lockout: the
        // lock exists to slow PIN guessing, and the password session is a
        // strictly stronger proof of the same person.
        if (owner.getPinFailedAttempts() != 0 || owner.getPinLockedUntil() != null) {
            owner.setPinFailedAttempts(0);
            owner.setPinLockedUntil(null);
            ownerRepository.save(owner);
        }

        String token = jwtTokenProvider.createToken(ownerId);

        return session(owner, token, jwtTokenProvider.getValidityMs(JwtTokenProvider.AUTH_METHOD_PASSWORD));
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

        return session(owner, null, null);
    }

    /**
     * Everything every sign-in path puts in its answer: who signed in, the
     * session, whether they may manage invites, and whether their gym still
     * needs its setup checklist. Built in one place so password login, PIN
     * login and the invite accept screen can never drift apart.
     */
    private AuthResponse session(Owner owner, String token, Long expiresAt) {
        return AuthResponse.builder()
                .token(token)
                .ownerId(owner.getId())
                .name(owner.getName())
                .email(owner.getEmail())
                .phoneNumber(owner.getPhoneNumber())
                .expiresAt(expiresAt)
                .isPlatformAdmin(Boolean.TRUE.equals(owner.getIsPlatformAdmin()))
                .setupIncomplete(setupIncomplete(owner))
                .build();
    }

    /**
     * True while the owner's gym has no plans at all — the state a gym is in
     * the moment its invite is accepted, and the reason the sign-in screen
     * sends a brand-new owner to the setup checklist instead of an empty
     * dashboard. A gym that has ever had a plan is left alone, so existing
     * installs keep landing where they always did.
     */
    private boolean setupIncomplete(Owner owner) {
        return owner.getGym() != null && planRepository.countByGymId(owner.getGym().getId()) == 0;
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
     * Signs the dashboard in with an owner's email + PIN — a 4–6 digit
     * code typed on the desk tablet, no keyboard or password manager
     * required. The PIN is checked only against the owner row that
     * matches the email, never any other owner's.
     *
     * <p>Unknown email, owner with no PIN and wrong PIN all answer with
     * the same generic error; the first two paths run a real BCrypt
     * compare against a dummy hash so their timing matches a wrong PIN
     * instead of leaking which case it was. Wrong attempts are counted on
     * the owner row: five lock that owner's PIN sign-in for ten minutes —
     * persisted, so the lock survives a backend restart and never affects
     * password login or any other owner. A successful sign-in clears the
     * counter.
     */
    public AuthResponse loginWithPin(PinLoginRequest request) {
        long now = System.currentTimeMillis();
        Owner owner = ownerRepository.findByEmail(request.getEmail()).orElse(null);

        if (owner == null || owner.getPin() == null || owner.getPin().isBlank()) {
            // Same work as a real comparison: response time cannot tell
            // "no such email" or "no PIN chosen yet" from a wrong PIN.
            passwordEncoder.matches(request.getPin(), dummyPinHash);
            auditLogService.record("PIN_LOGIN_FAILED", "OWNER", null,
                    owner == null ? "Unknown email" : "Owner has no PIN set", "SYSTEM",
                    gymIdOf(owner));
            throw new BadRequestException(PIN_GENERIC_ERROR);
        }

        LocalDateTime nowLocal = LocalDateTime.now(GYM_ZONE);
        if (owner.getPinLockedUntil() != null) {
            if (nowLocal.isBefore(owner.getPinLockedUntil())) {
                throw new BadRequestException(PIN_LOCKED_ERROR);
            }
            // The ten minutes are up: the owner gets a fresh five attempts.
            owner.setPinFailedAttempts(0);
            owner.setPinLockedUntil(null);
        }

        if (!passwordEncoder.matches(request.getPin(), owner.getPin())) {
            int failures = owner.getPinFailedAttempts() + 1;
            owner.setPinFailedAttempts(failures);
            if (failures >= PIN_MAX_FAILURES) {
                owner.setPinLockedUntil(nowLocal.plus(PIN_LOCK_MINUTES, ChronoUnit.MINUTES));
                auditLogService.record("PIN_LOCKED", "OWNER", owner.getId(),
                        "PIN sign-in locked for " + PIN_LOCK_MINUTES + " minutes", owner.getId().toString(),
                        gymIdOf(owner));
            }
            ownerRepository.save(owner);
            auditLogService.record("PIN_LOGIN_FAILED", "OWNER", owner.getId(),
                    "Wrong PIN entered (" + failures + "/" + PIN_MAX_FAILURES + ")", owner.getId().toString(),
                    gymIdOf(owner));
            // Even the fifth wrong PIN answers with the generic error; the
            // lockout message appears only once the lock is in force.
            throw new BadRequestException(PIN_GENERIC_ERROR);
        }

        owner.setPinFailedAttempts(0);
        owner.setPinLockedUntil(null);
        ownerRepository.save(owner);

        String token = jwtTokenProvider.createToken(owner.getId(), JwtTokenProvider.AUTH_METHOD_PIN);
        auditLogService.record("PIN_LOGIN", "OWNER", owner.getId(),
                "Dashboard opened with PIN", owner.getId().toString(), gymIdOf(owner));
        log.info("Owner {} opened the dashboard with PIN", owner.getId());

        return session(owner, token, now + jwtTokenProvider.getValidityMs(JwtTokenProvider.AUTH_METHOD_PIN));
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
                        "Wrong current PIN", ownerId.toString(), gymIdOf(owner));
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
                "Dashboard PIN updated", ownerId.toString(), gymIdOf(owner));
        log.info("Owner {} updated dashboard PIN", ownerId);
    }

    /** The gym an audit entry belongs to — null when the owner has none (V13). */
    private static UUID gymIdOf(Owner owner) {
        return owner != null && owner.getGym() != null ? owner.getGym().getId() : null;
    }
}