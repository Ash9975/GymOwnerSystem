package com.gym.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * What the settings form submits. Blank fields mean "leave unchanged" so the
 * masked secrets we echoed back never get written over the real ones.
 */
@Data
public class UpdateWhatsAppSettingsRequest {

    @NotBlank(message = "Choose a WhatsApp provider")
    @Pattern(regexp = "^(WALINK|META|TWILIO)$",
            message = "provider must be one of WALINK, META or TWILIO")
    private String provider;

    private String metaAccessToken;
    private String metaPhoneNumberId;
    private String metaBusinessAccountId;

    private String twilioAccountSid;
    private String twilioAuthToken;
    private String twilioFromNumber;
}
