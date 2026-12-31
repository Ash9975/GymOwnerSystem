package com.gym.backend.controller;

import com.gym.backend.dto.RazorpaySettingsDTO;
import com.gym.backend.dto.UpdateRazorpaySettingsRequest;
import com.gym.backend.security.UserDetailsImpl;
import com.gym.backend.service.RazorpaySettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Owner-only Razorpay configuration: paste the keys once and the join form
 * starts offering "Pay online" — no redeploy, no restarting the server.
 *
 * Secrets come back masked and are only written when they arrive unmasked, so
 * a round trip through the browser can never replace a real key with bullets.
 */
@RestController
@RequestMapping("/api/settings/razorpay")
@RequiredArgsConstructor
@Slf4j
public class RazorpaySettingsController {

    private final RazorpaySettingsService settingsService;

    @GetMapping
    public ResponseEntity<RazorpaySettingsDTO> getSettings(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        var gymId = userDetails.getGymId();
        return ResponseEntity.ok(RazorpaySettingsDTO.builder()
                .keyId(RazorpaySettingsService.mask(settingsService.keyId(gymId)))
                // Masked by the cipher, not by the raw value: a stored secret
                // is ciphertext, and showing its first four characters would
                // put part of the encrypted blob on the screen.
                .keySecret(settingsService.maskedKeySecret(gymId))
                .webhookSecret(settingsService.maskedWebhookSecret(gymId))
                .configured(settingsService.isConfigured(gymId))
                .build());
    }

    @PutMapping
    public ResponseEntity<Map<String, Object>> updateSettings(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @RequestBody UpdateRazorpaySettingsRequest request) {

        // Rotating payment credentials needs a password session — a PIN
        // token (auth_method=pin) gets a 403 here.
        userDetails.requirePasswordSession();

        var gymId = userDetails.getGymId();
        settingsService.save(gymId, request.getKeyId(), request.getKeySecret(), request.getWebhookSecret());

        boolean configured = settingsService.isConfigured(gymId);
        log.info("Gym {} Razorpay configured: {}", gymId, configured);

        return ResponseEntity.ok(Map.of(
                "configured", configured,
                "message", configured
                        ? "Saved. Visitors can now choose \"Pay online\" on the join form."
                        : "Saved, but both a Key ID and a Key Secret are needed before payments work."
        ));
    }
}
