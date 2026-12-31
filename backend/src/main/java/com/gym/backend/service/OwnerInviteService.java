package com.gym.backend.service;

import com.gym.backend.dto.AcceptInviteRequest;
import com.gym.backend.dto.AuthResponse;
import com.gym.backend.dto.CreateInviteRequest;
import com.gym.backend.dto.InviteCreatedDTO;
import com.gym.backend.dto.InviteDTO;
import com.gym.backend.dto.InvitePreviewDTO;
import com.gym.backend.entity.Gym;
import com.gym.backend.entity.Owner;
import com.gym.backend.entity.OwnerInvite;
import com.gym.backend.exception.BadRequestException;
import com.gym.backend.exception.ResourceNotFoundException;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.MembershipPlanRepository;
import com.gym.backend.repository.OwnerInviteRepository;
import com.gym.backend.repository.OwnerRepository;
import com.gym.backend.security.JwtTokenProvider;
import com.gym.backend.security.UserDetailsImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Invite-only onboarding: no public signup, no OTP, no self-service account.
 *
 * <p>A platform admin issues an invite, which creates the gym and its owner
 * in one transaction — the owner in {@code invited} state with a BCrypt hash
 * of a random password nobody knows, so the account exists but cannot be
 * signed into. The owner opens the one-time link, chooses a password, and the
 * account becomes active and hands back a session that lands on the setup
 * checklist.
 *
 * <p>Every link answer — unknown, expired, revoked, already used — is the
 * same sentence, so probing tokens learns nothing about which accounts
 * exist. The token itself is 32 random bytes shown once; only its SHA-256 is
 * stored, so the table cannot be replayed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OwnerInviteService {

    /** How long a link lives (V16). */
    public static final int VALIDITY_DAYS = 7;

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int TOKEN_BYTES = 32;

    /** The one answer every bad token gets — no "expired" vs "unknown". */
    public static final String LINK_ERROR = "This setup link is not valid or has expired.";

    private final OwnerInviteRepository inviteRepository;
    private final OwnerRepository ownerRepository;
    private final GymRepository gymRepository;
    private final MembershipPlanRepository planRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuditLogService auditLogService;

    /** Where the printed/mailed setup link points — the SPA, not the API. */
    @Value("${app.public-base-url:http://localhost:5173}")
    private String publicBaseUrl;

    private final SecureRandom random = new SecureRandom();

    /**
     * Create the gym, its owner in invited state, and the one-time link.
     *
     * <p>Duplicate email and duplicate phone are refused with a sentence that
     * says which one, before anything is written. An owner who was invited
     * before but never activated — their link was revoked or expired — is
     * reused rather than left blocking the address forever, so revoking a
     * invite does not permanently burn an email.
     */
    @Transactional
    public InviteCreatedDTO create(CreateInviteRequest request, UserDetailsImpl admin) {
        String email = request.getEmail().trim();
        String phone = request.getPhoneNumber().trim();
        String gymName = request.getGymName().trim();
        String ownerName = request.getOwnerName().trim();
        LocalDateTime now = LocalDateTime.now();

        Owner existing = ownerRepository.findByEmail(email).orElse(null);

        if (existing != null && existing.getAccountStatus() == Owner.AccountStatus.ACTIVE) {
            throw new BadRequestException("An account with this email already exists.");
        }
        if (existing != null
                && inviteRepository.countByOwnerIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfter(
                        existing.getId(), now) > 0) {
            throw new BadRequestException(
                    "An invite for this email is already pending. Revoke it before sending another.");
        }

        Owner phoneOwner = ownerRepository.findByPhoneNumber(phone).orElse(null);
        if (phoneOwner != null && (existing == null || !phoneOwner.getId().equals(existing.getId()))) {
            throw new BadRequestException("An account with this phone number already exists.");
        }

        Owner owner;
        Gym gym;

        if (existing != null) {
            // Re-issue to an owner who was invited and never activated.
            owner = existing;
            gym = owner.getGym();
            if (gym == null) {
                gym = newGym(gymName);
                gym = gymRepository.save(gym);
                owner.setGym(gym);
            } else if (!gymName.equals(gym.getName())) {
                gym.setName(gymName);
                gym = gymRepository.save(gym);
            }
            owner.setName(ownerName);
            owner.setPhoneNumber(phone);
        } else {
            gym = gymRepository.save(newGym(gymName));
            owner = ownerRepository.save(Owner.builder()
                    .name(ownerName)
                    .email(email)
                    // A BCrypt hash of 32 random bytes: nobody, including the
                    // admin, knows the password, so the account cannot be
                    // signed into before the owner chooses one.
                    .password(passwordEncoder.encode(randomToken()))
                    .phoneNumber(phone)
                    .gym(gym)
                    .isActive(false)
                    .accountStatus(Owner.AccountStatus.INVITED)
                    .isPlatformAdmin(false)
                    .build());
        }
        owner = ownerRepository.save(owner);

        String token = randomToken();
        OwnerInvite invite = inviteRepository.save(OwnerInvite.builder()
                .tokenHash(sha256(token))
                .email(email)
                .ownerName(ownerName)
                .phoneNumber(phone)
                .gymName(gym.getName())
                .gym(gym)
                .owner(owner)
                .createdBy(admin.getId())
                .expiresAt(now.plusDays(VALIDITY_DAYS))
                .build());

        auditLogService.record("INVITE_CREATED", "OWNER_INVITE", invite.getId(),
                "Invite for " + email + " (" + gym.getName() + "), link valid "
                        + VALIDITY_DAYS + " days", admin.getEmail(), gym.getId());

        log.info("Admin {} invited {} to gym {} (invite {})",
                admin.getEmail(), email, gym.getId(), invite.getId());

        return InviteCreatedDTO.builder()
                .invite(InviteDTO.from(invite))
                .setupUrl(base() + "/activate/" + token)
                .build();
    }

    /** Every invite, newest first. Never includes a token or its hash. */
    @Transactional(readOnly = true)
    public List<InviteDTO> list() {
        return inviteRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(InviteDTO::from)
                .toList();
    }

    /**
     * Kill a link that was sent to the wrong address or never delivered.
     * Already-accepted invites cannot be revoked — the account is live and
     * belongs to its owner now; deleting it would be a different operation.
     */
    @Transactional
    public void revoke(UUID inviteId, UserDetailsImpl admin) {
        OwnerInvite invite = inviteRepository.findById(inviteId)
                .orElseThrow(() -> new ResourceNotFoundException("OwnerInvite", "id", inviteId));

        if (invite.getUsedAt() != null) {
            throw new BadRequestException("This invite has already been accepted.");
        }
        if (invite.getRevokedAt() != null) {
            throw new BadRequestException("This invite has already been revoked.");
        }

        invite.setRevokedAt(LocalDateTime.now());
        inviteRepository.save(invite);

        auditLogService.record("INVITE_REVOKED", "OWNER_INVITE", invite.getId(),
                "Invite for " + invite.getEmail() + " revoked", admin.getEmail(),
                invite.getGym() != null ? invite.getGym().getId() : null);
        log.info("Admin {} revoked invite {} for {}", admin.getEmail(), invite.getId(),
                invite.getEmail());
    }

    /**
     * What the setup page renders before asking for a password. Same generic
     * error as a bad accept, so the page cannot be used to test tokens.
     */
    @Transactional(readOnly = true)
    public InvitePreviewDTO preview(String token) {
        OwnerInvite invite = usable(token);
        return InvitePreviewDTO.builder()
                .email(invite.getEmail())
                .gymName(invite.getGymName())
                .build();
    }

    /**
     * Choose the password: the account becomes active, the token is
     * consumed, and a session comes back so the owner lands straight on the
     * setup checklist instead of the login form.
     *
     * <p>One transaction: the password, the status flip and the consumed
     * token either all land or none do, so a crash cannot leave an active
     * account with a token that still works.
     */
    @Transactional
    public AuthResponse accept(String token, AcceptInviteRequest request) {
        OwnerInvite invite = usable(token);

        String password = request.getPassword() == null ? "" : request.getPassword();
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new BadRequestException(
                    "Choose a password of at least " + MIN_PASSWORD_LENGTH + " characters.");
        }

        Owner owner = invite.getOwner();
        owner.setPassword(passwordEncoder.encode(password));
        owner.setAccountStatus(Owner.AccountStatus.ACTIVE);
        owner.setIsActive(true);
        ownerRepository.save(owner);

        invite.setUsedAt(LocalDateTime.now());
        inviteRepository.save(invite);

        UUID gymId = invite.getGym() != null ? invite.getGym().getId() : null;
        auditLogService.record("INVITE_ACCEPTED", "OWNER_INVITE", invite.getId(),
                "Setup completed for gym " + invite.getGymName(), owner.getEmail(), gymId);
        log.info("Invite {} accepted by {} (gym {})", invite.getId(), owner.getEmail(), gymId);

        String jwt = jwtTokenProvider.createToken(owner.getId());
        boolean setupIncomplete = gymId == null || planRepository.countByGymId(gymId) == 0;

        return AuthResponse.builder()
                .token(jwt)
                .ownerId(owner.getId())
                .name(owner.getName())
                .email(owner.getEmail())
                .phoneNumber(owner.getPhoneNumber())
                .expiresAt(System.currentTimeMillis()
                        + jwtTokenProvider.getValidityMs(JwtTokenProvider.AUTH_METHOD_PASSWORD))
                .isPlatformAdmin(false)
                .setupIncomplete(setupIncomplete)
                .build();
    }

    /** Resolve a token to an invite it may still be used on, or refuse. */
    private OwnerInvite usable(String token) {
        if (token == null || token.isBlank()) {
            throw new BadRequestException(LINK_ERROR);
        }
        OwnerInvite invite = inviteRepository.findByTokenHash(sha256(token.trim()))
                .orElseThrow(() -> new BadRequestException(LINK_ERROR));
        if (!invite.isUsable()) {
            // Same sentence as an unknown token: a probe must not be able to
            // tell "expired" from "never existed" from "already used".
            throw new BadRequestException(LINK_ERROR);
        }
        return invite;
    }

    private Gym newGym(String name) {
        return Gym.builder()
                .name(name)
                .timezone("Asia/Kolkata")
                .build();
    }

    private String base() {
        String base = publicBaseUrl == null ? "" : publicBaseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    /** 32 random bytes, base64url: the token and the placeholder password. */
    private String randomToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed by every JVM; reaching here is a broken runtime.
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
