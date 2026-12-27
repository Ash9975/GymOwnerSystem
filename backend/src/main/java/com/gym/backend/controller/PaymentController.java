package com.gym.backend.controller;

import com.gym.backend.dto.CreatePaymentRequest;
import com.gym.backend.dto.PaymentDTO;
import com.gym.backend.entity.Payment;
import com.gym.backend.service.PaymentService;
import com.gym.backend.security.UserDetailsImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping
    public ResponseEntity<PaymentDTO> createPayment(
            @Valid @RequestBody CreatePaymentRequest request,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        PaymentDTO payment = paymentService.createPayment(request, userDetails.getGymId(), userDetails.getId());
        return ResponseEntity.ok(payment);
    }

    @GetMapping
    public ResponseEntity<Page<PaymentDTO>> getPayments(
            @AuthenticationPrincipal UserDetailsImpl userDetails,
            @PageableDefault Pageable pageable) {
        Page<PaymentDTO> payments = paymentService.getPayments(userDetails.getGymId(), pageable);
        return ResponseEntity.ok(payments);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaymentDTO> getPayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        PaymentDTO payment = paymentService.getPaymentById(id, userDetails.getGymId());
        return ResponseEntity.ok(payment);
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<PaymentDTO> updatePaymentStatus(
            @PathVariable UUID id,
            @RequestParam Payment.PaymentStatus status,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        PaymentDTO payment = paymentService.updatePaymentStatus(id, status, userDetails.getGymId());
        return ResponseEntity.ok(payment);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetailsImpl userDetails) {
        paymentService.deletePayment(id, userDetails.getGymId());
        return ResponseEntity.noContent().build();
    }
}