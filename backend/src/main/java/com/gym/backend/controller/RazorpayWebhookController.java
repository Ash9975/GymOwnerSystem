package com.gym.backend.controller;

import com.gym.backend.entity.Payment;
import com.gym.backend.repository.PaymentRepository;
import com.gym.backend.service.RazorpayPaymentService;
import com.gym.backend.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/webhooks/razorpay")
@RequiredArgsConstructor
@Slf4j
public class RazorpayWebhookController {

    private final PaymentRepository paymentRepository;
    private final RazorpayPaymentService razorpayPaymentService;
    private final PaymentService paymentService;

    @PostMapping
    public ResponseEntity<String> handleWebhook(HttpServletRequest request) {
        try {
            String signature = request.getHeader("X-Razorpay-Signature");

            // Read request body
            String body = request.getReader().lines()
                    .collect(Collectors.joining());

            // Verify signature
            if (!verifySignature(body, signature)) {
                log.warn("Invalid Razorpay webhook signature");
                return ResponseEntity.status(403).body("Invalid signature");
            }

            // Process webhook
            razorpayPaymentService.processWebhook(body);

            return ResponseEntity.ok("OK");
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error processing webhook");
        }
    }

    private boolean verifySignature(String body, String signature) {
        try {
            String webhookSecret = System.getenv("RAZORPAY_WEBHOOK_SECRET");
            if (webhookSecret == null) {
                log.warn("RAZORPAY_WEBHOOK_SECRET not configured");
                return true; // Skip verification in development
            }

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((body + webhookSecret).getBytes(StandardCharsets.UTF_8));
            String generatedSignature = bytesToHex(hash);

            return generatedSignature.equals(signature);
        } catch (Exception e) {
            log.error("Error verifying Razorpay signature: {}", e.getMessage());
            return false;
        }
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte b : bytes) {
            result.append(String.format("%02x", b));
        }
        return result.toString();
    }
}