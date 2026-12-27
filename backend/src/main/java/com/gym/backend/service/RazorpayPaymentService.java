package com.gym.backend.service;

import com.gym.backend.entity.Payment;
import com.gym.backend.repository.PaymentRepository;
import com.google.gson.JsonObject;
import com.google.gson.Gson;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayPaymentService {

    private final PaymentRepository paymentRepository;
    private final Gson gson = new Gson();

    public void processWebhook(String payload) {
        try {
            JsonObject json = gson.fromJson(payload, JsonObject.class);
            String eventType = json.get("event").getAsString();

            log.info("Processing Razorpay webhook event: {}", eventType);

            switch (eventType) {
                case "payment.success":
                    handlePaymentSuccess(json);
                    break;
                case "payment.failed":
                    handlePaymentFailed(json);
                    break;
                case "payment.refund":
                    handlePaymentRefund(json);
                    break;
                default:
                    log.info("Unhandled event type: {}", eventType);
            }
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook: {}", e.getMessage(), e);
        }
    }

    private void handlePaymentSuccess(JsonObject json) {
        try {
            JsonObject payment = json.getAsJsonObject("payload").getAsJsonObject("payment");
            String paymentId = payment.get("id").getAsString();
            String orderId = payment.get("order_id").getAsString();
            String status = payment.get("status").getAsString();

            // Find existing payment
            Payment existingPayment = paymentRepository.findByTransactionId(paymentId)
                    .orElse(null);

            if (existingPayment == null) {
                // Search by order ID
                existingPayment = paymentRepository.findByTransactionId(orderId)
                        .orElse(null);
            }

            if (existingPayment != null && existingPayment.getPaymentStatus() != Payment.PaymentStatus.COMPLETED) {
                existingPayment.setPaymentStatus(Payment.PaymentStatus.COMPLETED);
                existingPayment.setPaymentDate(LocalDate.now());
                paymentRepository.save(existingPayment);

                log.info("Payment {} marked as completed", paymentId);
            }
        } catch (Exception e) {
            log.error("Error handling payment success: {}", e.getMessage(), e);
        }
    }

    private void handlePaymentFailed(JsonObject json) {
        try {
            JsonObject payment = json.getAsJsonObject("payload").getAsJsonObject("payment");
            String paymentId = payment.get("id").getAsString();
            String description = payment.has("description") ? payment.get("description").getAsString() : "Payment failed";

            Payment existingPayment = paymentRepository.findByTransactionId(paymentId)
                    .orElse(null);

            if (existingPayment != null) {
                existingPayment.setPaymentStatus(Payment.PaymentStatus.FAILED);
                existingPayment.setNotes(description);
                paymentRepository.save(existingPayment);
            }
        } catch (Exception e) {
            log.error("Error handling payment failure: {}", e.getMessage(), e);
        }
    }

    private void handlePaymentRefund(JsonObject json) {
        try {
            JsonObject payment = json.getAsJsonObject("payload").getAsJsonObject("payment");
            String paymentId = payment.get("id").getAsString();

            Payment existingPayment = paymentRepository.findByTransactionId(paymentId)
                    .orElse(null);

            if (existingPayment != null) {
                existingPayment.setPaymentStatus(Payment.PaymentStatus.REFUNDED);
                paymentRepository.save(existingPayment);
            }
        } catch (Exception e) {
            log.error("Error handling payment refund: {}", e.getMessage(), e);
        }
    }
}