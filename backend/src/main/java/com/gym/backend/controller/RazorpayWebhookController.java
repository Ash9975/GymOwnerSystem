package com.gym.backend.controller;

import com.gym.backend.service.RazorpayPaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.util.stream.Collectors;

/**
 * Razorpay's server-to-server callback: payment captured, failed, or
 * refunded.
 *
 * <p>Deliberately thin. The signature check and everything it authorises
 * live in {@link RazorpayPaymentService}, because verifying a body and then
 * acting on it in two different classes is how the act drifts away from the
 * proof. The one job here is reading the raw body exactly as Razorpay sent
 * it — the HMAC covers those bytes, so nothing may re-serialise them.
 *
 * <p>Non-2xx responses make Razorpay retry, which is the behaviour we want
 * for genuine failures and the reason unfixable events are acknowledged
 * with 200 after being logged instead of bounced forever.
 */
@RestController
@RequestMapping("/api/webhooks/razorpay")
@RequiredArgsConstructor
@Slf4j
public class RazorpayWebhookController {

    private final RazorpayPaymentService razorpayPaymentService;

    @PostMapping
    public ResponseEntity<String> handleWebhook(HttpServletRequest request) {
        String signature = request.getHeader("X-Razorpay-Signature");

        String body;
        try {
            body = request.getReader().lines().collect(Collectors.joining());
        } catch (Exception e) {
            log.error("Could not read Razorpay webhook body: {}", e.getMessage());
            return ResponseEntity.status(500).body("Could not read request body");
        }

        try {
            var result = razorpayPaymentService.processWebhook(body, signature);
            return ResponseEntity.status(result.status()).body(result.message());
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error processing webhook");
        }
    }
}
