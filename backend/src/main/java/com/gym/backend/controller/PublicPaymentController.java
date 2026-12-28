package com.gym.backend.controller;

import com.gym.backend.dto.MemberPaymentDetailsDTO;
import com.gym.backend.dto.RenewPaymentVerifyRequestDTO;
import com.gym.backend.dto.RazorpayOrderResponseDTO;
import com.gym.backend.service.MemberPaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * The page a member lands on when they tap the renewal link in their expiry
 * WhatsApp. Unauthenticated by necessity — the member has no account, only
 * the token they were sent — and deliberately narrow: read the bill, open an
 * order, confirm a payment. Nothing else about the member is reachable from
 * here, and a token that does not exist is a 404 rather than a different
 * error, so a stranger learns nothing by walking tokens.
 */
@RestController
@RequestMapping("/api/public/pay")
@RequiredArgsConstructor
@Slf4j
public class PublicPaymentController {

    private final MemberPaymentService memberPaymentService;

    /**
     * What is owed, for the page to render.
     *
     * The variable name is spelled out rather than inferred: Spring has to
     * read it from the compiled class, and a build that drops the
     * {@code -parameters} flag (an IDE rebuild, for instance) would otherwise
     * turn every one of these endpoints into a 400 at runtime.
     */
    @GetMapping("/{token}")
    public ResponseEntity<MemberPaymentDetailsDTO> details(@PathVariable("token") String token) {
        return ResponseEntity.ok(memberPaymentService.details(token));
    }

    /**
     * Open a Razorpay order for this renewal. The amount is computed from
     * the member's plan server-side, so the browser can only ever be asked
     * to pay the gym's real price.
     */
    @PostMapping("/{token}/order")
    public ResponseEntity<RazorpayOrderResponseDTO> createOrder(@PathVariable("token") String token) {
        return ResponseEntity.ok(memberPaymentService.createOrder(token));
    }

    /**
     * Confirm a completed checkout and roll the membership forward.
     *
     * The signature is verified server-side against the stored key secret;
     * a forged "success" body changes nothing.
     */
    @PostMapping("/{token}/verify")
    public ResponseEntity<Map<String, Object>> verify(
            @PathVariable("token") String token,
            @Valid @RequestBody RenewPaymentVerifyRequestDTO request) {
        return ResponseEntity.ok(memberPaymentService.verify(token, request));
    }
}
