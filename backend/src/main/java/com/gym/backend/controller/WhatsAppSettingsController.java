package com.gym.backend.controller;

import com.gym.backend.dto.UpdateWhatsAppSettingsRequest;
import com.gym.backend.dto.WhatsAppSettingsDTO;
import com.gym.backend.integration.whatsapp.provider.WhatsAppProviderFactory;
import com.gym.backend.security.UserDetailsImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Owner-only WhatsApp configuration: pick a driver, paste its credentials,
 * send a test message to your own phone before trusting it with real members.
 */
@RestController
@RequestMapping("/api/settings/whatsapp")
@RequiredArgsConstructor
@Slf4j
public class WhatsAppSettingsController {

    private final WhatsAppProviderFactory providerFactory;

    @GetMapping
    public ResponseEntity<WhatsAppSettingsDTO> getSettings(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        return ResponseEntity.ok(providerFactory.describe(userDetails.getGymId()));
    }

    @PutMapping
    public ResponseEntity<Map<String, Object>> updateSettings(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @Valid @RequestBody UpdateWhatsAppSettingsRequest request) {

        // Rotating WhatsApp credentials needs a password session — a PIN
        // token (auth_method=pin) gets a 403 here.
        userDetails.requirePasswordSession();

        var gymId = userDetails.getGymId();

        providerFactory.writeSetting(gymId, WhatsAppProviderFactory.KEY_PROVIDER,
                request.getProvider(), "Active WhatsApp delivery driver");

        // Only persist fields that arrived non-blank: blank is how the client
        // says "I didn't touch this", which keeps the masked echo from
        // overwriting a stored secret with bullet characters.
        saveIfPresent(gymId, WhatsAppProviderFactory.KEY_META_TOKEN,
                request.getMetaAccessToken(), "Meta access token");
        saveIfPresent(gymId, WhatsAppProviderFactory.KEY_META_PHONE_ID,
                request.getMetaPhoneNumberId(), "Meta phone number ID");
        saveIfPresent(gymId, WhatsAppProviderFactory.KEY_META_BUSINESS_ID,
                request.getMetaBusinessAccountId(), "Meta business account ID");
        saveIfPresent(gymId, WhatsAppProviderFactory.KEY_TWILIO_SID,
                request.getTwilioAccountSid(), "Twilio account SID");
        saveIfPresent(gymId, WhatsAppProviderFactory.KEY_TWILIO_TOKEN,
                request.getTwilioAuthToken(), "Twilio auth token");
        saveIfPresent(gymId, WhatsAppProviderFactory.KEY_TWILIO_FROM,
                request.getTwilioFromNumber(), "Twilio sender number");

        log.info("Gym {} set WhatsApp provider to {}", gymId, request.getProvider());

        // Judge the saved choice on its own merits — resolve() would report the
        // deep-link fallback as configured and tell the owner all is well.
        var selected = providerFactory.buildProvider(gymId, request.getProvider());
        return ResponseEntity.ok(Map.of(
                "selected", selected.id(),
                "configured", selected.isConfigured(),
                "message", selected.isConfigured()
                        ? "Saved. " + selected.displayName() + " is active."
                        : "Saved, but " + selected.displayName()
                                + " still needs its credentials before it can send."
        ));
    }

    private void saveIfPresent(java.util.UUID gymId, String key, String value, String description) {
        if (value != null && !value.isBlank() && !isMasked(value)) {
            providerFactory.writeSetting(gymId, key, value.trim(), description);
        }
    }

    /** A value we masked on the way out must never be written back as-is. */
    private static boolean isMasked(String value) {
        return value.contains("•");
    }
}
