package com.gym.backend.dto;

import com.gym.backend.entity.PublicRegistrationRequest;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A join request waiting on the owner.
 *
 * Deliberately narrow: the owner needs who, which plan, how they'll pay and
 * when they asked — not the visitor's IP address or the raw QR token.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PendingRegistrationDTO {

    private UUID id;
    private String fullName;
    private String phoneNumber;
    private String email;
    private String planName;
    private String amount;
    private String paymentMethod;
    private String notes;
    private LocalDateTime createdAt;

    public static PendingRegistrationDTO fromEntity(PublicRegistrationRequest request, String planName) {
        return PendingRegistrationDTO.builder()
                .id(request.getId())
                .fullName(request.getFullName())
                .phoneNumber(request.getPhoneNumber())
                .email(request.getEmail())
                .planName(planName)
                .paymentMethod(request.getPaymentMethod())
                .notes(request.getNotes())
                .createdAt(request.getCreatedAt())
                .build();
    }
}
