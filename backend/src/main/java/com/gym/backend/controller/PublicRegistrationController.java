package com.gym.backend.controller;

import com.gym.backend.dto.PublicRegistrationRequestDTO;
import com.gym.backend.dto.MembershipPlanDTO;
import com.gym.backend.dto.RazorpayOrderRequestDTO;
import com.gym.backend.dto.RazorpayOrderResponseDTO;
import com.gym.backend.dto.RazorpayVerifyRequestDTO;
import com.gym.backend.entity.PublicRegistrationRequest;
import com.gym.backend.service.QRRegistrationService;
import com.gym.backend.service.RazorpayJoinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unauthenticated endpoints a prospective member reaches after scanning the
 * gym's QR code. SecurityConfig permits /api/public/** -- everything here is
 * deliberately limited to what a stranger needs: read the plan list, submit a
 * join request, pay for it. No member data, no payment history, no owner detail.
 */
@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
@Slf4j
public class PublicRegistrationController {

    private final QRRegistrationService qrRegistrationService;
    private final RazorpayJoinService razorpayJoinService;

    /** Plans a visitor can pick from. Empty list rather than 404 so the join form can render. */
    @GetMapping("/plans")
    public ResponseEntity<List<MembershipPlanDTO>> getPlans(@RequestParam("gymId") UUID gymId) {
        return ResponseEntity.ok(qrRegistrationService.getPublicPlans(gymId));
    }

    /**
     * Whether this gym can take online payments at all.
     *
     * Asked before the form renders so "Pay online" can be shown disabled with
     * a reason, rather than letting someone fill in the whole form and only
     * then discover the keys were never added.
     */
    @GetMapping("/razorpay/status")
    public ResponseEntity<Map<String, Object>> razorpayStatus(@RequestParam("gymId") UUID gymId) {
        return ResponseEntity.ok(razorpayJoinService.status(gymId));
    }

    /**
     * Submit a join request from the QR landing page.
     *
     * Returns 201 with the registration id so the member sees a reference, and
     * never leaks whether the phone number already exists -- that would let
     * anyone enumerate a gym's members.
     */
    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(
            @Valid @RequestBody PublicRegistrationRequestDTO request,
            @RequestHeader(value = "X-Forwarded-For", required = false) String ipAddress) {

        PublicRegistrationRequest registration = qrRegistrationService.createRegistrationRequest(
                request,
                ipAddress != null ? ipAddress.split(",")[0].trim() : "unknown"
        );

        log.info("Public registration {} received for gym {}", registration.getId(), request.getGymId());

        return ResponseEntity
                .status(201)
                .body(Map.of(
                        "registrationId", registration.getId().toString(),
                        "status", registration.getStatus().name(),
                        "message", "Your join request has been received. The gym will confirm shortly."
                ));
    }

    /**
     * Open a Razorpay order against a join request the visitor just created.
     *
     * The amount is computed from the plan on the server, so the browser can
     * only ever be asked to pay the gym's real price.
     */
    @PostMapping("/razorpay/order")
    public ResponseEntity<RazorpayOrderResponseDTO> createOrder(
            @Valid @RequestBody RazorpayOrderRequestDTO request) {
        return ResponseEntity.ok(razorpayJoinService.createOrder(request.getRegistrationId()));
    }

    /**
     * Confirm a completed checkout and record the money.
     *
     * Signature is verified server-side against the stored key secret; a
     * forged "success" body changes nothing.
     */
    @PostMapping("/razorpay/verify")
    public ResponseEntity<Map<String, Object>> verify(
            @Valid @RequestBody RazorpayVerifyRequestDTO request) {
        return ResponseEntity.ok(razorpayJoinService.verify(request));
    }
}
