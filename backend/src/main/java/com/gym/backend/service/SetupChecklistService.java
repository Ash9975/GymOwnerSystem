package com.gym.backend.service;

import com.gym.backend.dto.SetupChecklistDTO;
import com.gym.backend.repository.MembershipPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * The four things a brand-new gym needs before it can run: a plan to sell,
 * keys if it takes money online, a dashboard PIN, and a signed join link to
 * print. Answered live from the owner's own gym so the checklist cannot go
 * stale — ticking a box by hand and forgetting the real setting is the
 * failure this page exists to prevent.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SetupChecklistService {

    private final MembershipPlanRepository planRepository;
    private final RazorpaySettingsService razorpaySettings;
    private final OwnerService ownerService;

    /** Signs the gym reference inside the printed QR; empty means no link can be minted. */
    @Value("${app.qr-signing-secret:}")
    private String qrSigningSecret;

    @Transactional(readOnly = true)
    public SetupChecklistDTO checklist(UUID ownerId, UUID gymId) {
        long plans = gymId == null ? 0 : planRepository.countByGymId(gymId);
        boolean razorpay = gymId != null && razorpaySettings.isConfigured(gymId);
        boolean pin = ownerService.hasPin(ownerId);
        boolean qr = qrSigningSecret != null && !qrSigningSecret.isBlank();

        return SetupChecklistDTO.builder()
                .planCount(plans)
                .plansConfigured(plans > 0)
                .razorpayConfigured(razorpay)
                .pinConfigured(pin)
                .qrSigningConfigured(qr)
                .complete(plans > 0 && razorpay && pin && qr)
                .build();
    }
}
