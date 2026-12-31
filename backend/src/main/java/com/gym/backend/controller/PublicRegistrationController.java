package com.gym.backend.controller;

import com.gym.backend.dto.PublicRegistrationRequestDTO;
import com.gym.backend.dto.PublicRegistrationResponseDTO;
import com.gym.backend.dto.MembershipPlanDTO;
import com.gym.backend.dto.RazorpayOrderRequestDTO;
import com.gym.backend.dto.RazorpayOrderResponseDTO;
import com.gym.backend.dto.RazorpayVerifyRequestDTO;
import com.gym.backend.service.GymTokenService;
import com.gym.backend.service.QRRegistrationService;
import com.gym.backend.service.RazorpayJoinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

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
    private final GymTokenService gymTokens;

    /**
     * Plans a visitor can pick from. Empty list rather than 404 so the join
     * form can render. The gym comes from the signed token only.
     */
    @GetMapping("/plans")
    public ResponseEntity<List<MembershipPlanDTO>> getPlans(@RequestParam("gymId") String token) {
        return ResponseEntity.ok(qrRegistrationService.getPublicPlans(gymTokens.resolve(token).getId()));
    }

    /**
     * Whether this gym can take online payments at all.
     *
     * Asked before the form renders so "Pay online" can be shown disabled with
     * a reason, rather than letting someone fill in the whole form and only
     * then discover the keys were never added.
     */
    @GetMapping("/razorpay/status")
    public ResponseEntity<Map<String, Object>> razorpayStatus(@RequestParam("gymId") String token) {
        return ResponseEntity.ok(razorpayJoinService.status(gymTokens.resolve(token).getId()));
    }

    /**
     * Submit a join request from the QR landing page.
     *
     * <p>Two outcomes, and the status code says which: 201 when a member was
     * created (with {@code whatsappStatus} reporting whether the welcome went
     * out, was queued for a manual tap, or failed), 200 with
     * {@code RENEWAL_REQUIRED} when this phone already belongs to a member of
     * this gym — a prompt to renew, never a duplicate member and never a
     * detail about the member.
     *
     * <p>The gym in the body must be a valid signed token; anything else is a
     * 400 before a row is written.
     */
    @PostMapping("/register")
    public ResponseEntity<PublicRegistrationResponseDTO> register(
            @Valid @RequestBody PublicRegistrationRequestDTO request,
            @RequestHeader(value = "X-Forwarded-For", required = false) String ipAddress) {

        PublicRegistrationResponseDTO result = qrRegistrationService.createRegistrationRequest(
                request,
                ipAddress != null ? ipAddress.split(",")[0].trim() : "unknown"
        );

        // Deliberately does not echo the gym token back into the log: it is
        // the link to the join form, not an identifier.
        log.info("Public registration {} -> {}",
                result.getRegistrationId(), result.getStatus());

        int statusCode = PublicRegistrationResponseDTO.STATUS_REGISTERED.equals(result.getStatus())
                ? 201
                : 200;
        return ResponseEntity.status(statusCode).body(result);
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
