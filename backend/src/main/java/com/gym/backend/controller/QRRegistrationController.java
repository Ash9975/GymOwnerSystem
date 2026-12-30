package com.gym.backend.controller;

import com.gym.backend.dto.PendingRegistrationDTO;
import com.gym.backend.dto.PublicRegistrationRequestDTO;
import com.gym.backend.dto.PublicRegistrationResponseDTO;
import com.gym.backend.entity.PublicRegistrationRequest;
import com.gym.backend.repository.MembershipPlanRepository;
import com.gym.backend.service.GymTokenService;
import com.gym.backend.service.QRRegistrationService;
import com.gym.backend.security.UserDetailsImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/qr")
@RequiredArgsConstructor
@Slf4j
public class QRRegistrationController {

    private final QRRegistrationService qrRegistrationService;
    private final MembershipPlanRepository planRepository;
    private final GymTokenService gymTokens;

    @GetMapping("/code")
    public ResponseEntity<Resource> downloadQRCode(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            // Screen and print need different resolutions: the on-screen card
            // is small, the poster is not. Clamped in the service.
            @RequestParam(defaultValue = "300") int size) {
        byte[] qrCodeImage = qrRegistrationService.generateQRCodeImage(
                userDetails.getGymId(), size);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_PNG_VALUE)
                .body(new ByteArrayResource(qrCodeImage));
    }

    @GetMapping("/info")
    public ResponseEntity<String> getQRInfo(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        String info = qrRegistrationService.getRegistrationUrl(userDetails.getGymId());
        return ResponseEntity.ok(info);
    }

    @PostMapping("/register")
    public ResponseEntity<PublicRegistrationResponseDTO> registerMember(
            @Valid @RequestBody PublicRegistrationRequestDTO request,
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @RequestHeader(value = "X-Forwarded-For", required = false) String ipAddress) {

        // This endpoint is behind the owner's own login, so the gym is the
        // caller's — signed here rather than taken from the body, which keeps
        // one rule for every entry into the public flow: only a signed token
        // names a gym.
        request.setGymId(gymTokens.sign(userDetails.getGymId()));

        PublicRegistrationResponseDTO result = qrRegistrationService.createRegistrationRequest(
                request, ipAddress != null ? ipAddress.split(",")[0].trim() : "unknown"
        );

        int statusCode = PublicRegistrationResponseDTO.STATUS_REGISTERED.equals(result.getStatus())
                ? 201
                : 200;
        return ResponseEntity.status(statusCode).body(result);
    }

    /**
     * Approve a join request. Creates the member, opens the membership,
     * records the payment and sends the welcome WhatsApp — see
     * QRRegistrationService.activateRegistration.
     */
    @PostMapping("/activate/{id}")
    public ResponseEntity<Map<String, Object>> activateRegistration(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {

        return ResponseEntity.ok(
                qrRegistrationService.activateRegistration(id, userDetails.getGymId()));
    }

    /**
     * Joins waiting for a yes. Shown at the top of the Members screen — the
     * one place an owner already looks for people.
     */
    @GetMapping("/pending")
    public ResponseEntity<List<PendingRegistrationDTO>> getPendingRegistrations(
            @AuthenticationPrincipal UserDetailsImpl userDetails) {

        List<PendingRegistrationDTO> pending = qrRegistrationService
                .getPendingRegistrations(userDetails.getGymId())
                .stream()
                .map(r -> PendingRegistrationDTO.fromEntity(r, planName(r)))
                .toList();

        return ResponseEntity.ok(pending);
    }

    /** Plan names come from a lookup by id, since the registration only stores the id. */
    private String planName(PublicRegistrationRequest request) {
        if (request.getSelectedPlanId() == null) {
            return null;
        }
        return planRepository.findById(request.getSelectedPlanId())
                .map(com.gym.backend.entity.MembershipPlan::getName)
                .orElse("Unknown plan");
    }
}