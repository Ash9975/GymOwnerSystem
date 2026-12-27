package com.gym.backend.dto;

import com.gym.backend.entity.Member;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.UUID;

/** A member whose membership is about to lapse, or already has. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExpiringMemberDTO {

    private UUID id;
    private String fullName;
    private String phoneNumber;
    private LocalDate expiryDate;
    private long daysRemaining;
    private boolean alreadyExpired;
    private String planName;
    private String amount;

    public static ExpiringMemberDTO fromEntity(Member member, boolean alreadyExpired) {
        LocalDate expiry = member.getMembershipExpiryDate();
        long days = expiry == null
                ? 0
                : java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), expiry);

        return ExpiringMemberDTO.builder()
                .id(member.getId())
                .fullName(member.getFullName())
                .phoneNumber(member.getPhoneNumber())
                .expiryDate(expiry)
                .daysRemaining(days)
                .alreadyExpired(alreadyExpired)
                .planName(member.getPlan() != null ? member.getPlan().getName() : null)
                .amount(member.getMembershipAmount() != null
                        ? member.getMembershipAmount().toPlainString() : null)
                .build();
    }
}
