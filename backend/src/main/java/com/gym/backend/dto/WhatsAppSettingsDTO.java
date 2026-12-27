package com.gym.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Settings payload for the WhatsApp card: current driver, its credentials, and the choices. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WhatsAppSettingsDTO {

    private String selected;
    private boolean configured;
    private List<WhatsAppProviderInfoDTO> providers;

    private String metaAccessToken;
    private String metaPhoneNumberId;
    private String metaBusinessAccountId;

    private String twilioAccountSid;
    private String twilioAuthToken;
    private String twilioFromNumber;
}
