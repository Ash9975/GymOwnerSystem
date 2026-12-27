package com.gym.backend.controller;

import com.gym.backend.integration.whatsapp.provider.WhatsAppProviderFactory;
import com.gym.backend.security.UserDetailsImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Sends a test message to the owner's own phone so a misconfigured driver is
 * caught at the settings screen rather than on a member's birthday.
 *
 * The recipient is always the signed-in owner — deliberately not a free-form
 * number, which would turn this endpoint into an open relay for spam.
 */
@RestController
@RequestMapping("/api/settings/whatsapp")
@RequiredArgsConstructor
@Slf4j
public class WhatsAppTestController {

    private final com.gym.backend.integration.whatsapp.provider.WhatsAppProviderFactory providerFactory;
    private final com.gym.backend.integration.whatsapp.WhatsAppService whatsAppService;

    @PostMapping("/test")
    public ResponseEntity<Map<String, Object>> sendTest(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {

        String ownerPhone = userDetails.getPhoneNumber();
        if (ownerPhone == null || ownerPhone.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "Your account has no phone number on file. Add one in Settings first."
            ));
        }

        // Test the driver the owner selected, not the fallback resolve()
        // substitutes — a test that silently passes via the deep link would
        // certify credentials that don't work.
        var gymId = userDetails.getGymId();
        var provider = providerFactory.buildProvider(
                gymId,
                providerFactory.readSetting(gymId, WhatsAppProviderFactory.KEY_PROVIDER,
                        com.gym.backend.integration.whatsapp.provider.WaLinkProvider.ID));
        if (!provider.isConfigured()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", provider.displayName() + " is not configured yet."
            ));
        }

        try {
            String link = provider.send(ownerPhone,
                    "IronPulse test message — your WhatsApp integration is working. "
                            + "You can ignore this.");

            // The deep-link driver hands back a URL instead of sending; say so
            // rather than claiming a message was delivered.
            boolean isLink = provider.id().equals(
                    com.gym.backend.integration.whatsapp.provider.WaLinkProvider.ID);

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "driver", provider.id(),
                    "sent", !isLink,
                    "link", link,
                    "message", isLink
                            ? "Tap open in WhatsApp, then press send to finish the test."
                            : "Test message sent to " + ownerPhone + "."
            ));
        } catch (com.gym.backend.integration.whatsapp.provider.WhatsAppSendException e) {
            log.warn("WhatsApp test send failed for gym {}", userDetails.getGymId(), e);
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", e.getMessage()
            ));
        }
    }
}
