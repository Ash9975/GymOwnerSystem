package com.gym.backend.dto;

import com.gym.backend.entity.Member;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
public class MemberDTO {
    private UUID id;
    private String fullName;
    private String phoneNumber;
    private String email;
    private LocalDate membershipStartDate;
    private LocalDate membershipExpiryDate;
    private BigDecimal membershipAmount;
    private Member.PaymentStatus paymentStatus;
    private String notes;
    private Boolean isActive;
    private Member.RegistrationSource registrationSource;
    private UUID planId;
    private String planName;
    private UUID gymId;

    public static MemberDTO fromEntity(Member member) {
        return MemberDTO.builder()
                .id(member.getId())
                .fullName(member.getFullName())
                .phoneNumber(member.getPhoneNumber())
                .email(member.getEmail())
                .membershipStartDate(member.getMembershipStartDate())
                .membershipExpiryDate(member.getMembershipExpiryDate())
                .membershipAmount(member.getMembershipAmount())
                .paymentStatus(member.getPaymentStatus())
                .notes(member.getNotes())
                .isActive(member.getIsActive())
                .registrationSource(member.getRegistrationSource())
                .planId(member.getPlan() != null ? member.getPlan().getId() : null)
                .planName(member.getPlan() != null ? member.getPlan().getName() : null)
                .gymId(member.getGym() != null ? member.getGym().getId() : null)
                .build();
    }
}