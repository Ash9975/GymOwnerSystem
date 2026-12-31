package com.gym.backend.config;

import com.gym.backend.entity.Gym;
import com.gym.backend.entity.Owner;
import com.gym.backend.repository.GymRepository;
import com.gym.backend.repository.OwnerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the single initial owner account on first startup.
 *
 * <p>Configuration (environment variables):
 * <ul>
 *   <li>{@code OWNER_EMAIL} - owner login email (required on first run)</li>
 *   <li>{@code OWNER_PASSWORD} - owner login password, min 8 chars (required on first run)</li>
 *   <li>{@code OWNER_NAME} - display name (optional, default "Gym Owner")</li>
 *   <li>{@code OWNER_GYM_NAME} - gym name if no gym exists yet (optional, default "My Gym")</li>
 * </ul>
 *
 * <p>Safety guarantees:
 * <ul>
 *   <li>Runs only when the owners table is empty - existing credentials are never overwritten.</li>
 *   <li>Idempotent: restarting the application never creates a second owner.</li>
 *   <li>The password is stored only as a BCrypt hash (strength 12).</li>
 *   <li>If no owner exists and the environment variables are missing, startup fails
 *       with a clear configuration error instead of creating an unusable account.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
// First of the startup runners: the account and gym have to exist before
// anything that seeds per-gym settings looks at how many gyms there are.
@Order(Ordered.HIGHEST_PRECEDENCE)
public class OwnerInitializer implements ApplicationRunner {

    private static final int MIN_PASSWORD_LENGTH = 8;

    private final OwnerRepository ownerRepository;
    private final GymRepository gymRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${owner.setup.email:}")
    private String ownerEmail;

    @Value("${owner.setup.password:}")
    private String ownerPassword;

    @Value("${owner.setup.name:Gym Owner}")
    private String ownerName;

    @Value("${owner.setup.gym-name:My Gym}")
    private String gymName;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (ownerRepository.count() > 0) {
            log.info("Owner setup: owner account already exists - skipping initialization. "
                    + "Existing credentials are never overwritten.");
            return;
        }

        if (isBlank(ownerEmail) || isBlank(ownerPassword)) {
            throw new IllegalStateException(
                    "Owner setup failed: no owner account exists and the OWNER_EMAIL / OWNER_PASSWORD "
                    + "environment variables are not configured. Set both environment variables "
                    + "and restart the application.");
        }
        if (!ownerEmail.contains("@") || ownerEmail.isBlank()) {
            throw new IllegalStateException(
                    "Owner setup failed: OWNER_EMAIL must be a valid email address (got: " + ownerEmail + ").");
        }
        if (ownerPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "Owner setup failed: OWNER_PASSWORD must be at least "
                    + MIN_PASSWORD_LENGTH + " characters long.");
        }

        Gym gym = gymRepository.findByName(gymName).orElseGet(() ->
                gymRepository.save(Gym.builder()
                        .name(gymName)
                        .timezone("Asia/Kolkata")
                        .build()));

        Owner owner = ownerRepository.save(Owner.builder()
                .name(isBlank(ownerName) ? "Gym Owner" : ownerName)
                .email(ownerEmail.trim())
                .password(passwordEncoder.encode(ownerPassword))
                .gym(gym)
                // The first account of a fresh install is the one that hands
                // out invites to every gym that follows it.
                .isPlatformAdmin(true)
                .accountStatus(Owner.AccountStatus.ACTIVE)
                .build());

        log.info("Owner setup: created initial owner account '{}' for gym '{}' "
                + "(password stored as BCrypt hash).", owner.getEmail(), gym.getName());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
