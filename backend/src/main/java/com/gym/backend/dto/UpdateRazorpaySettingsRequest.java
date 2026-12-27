package com.gym.backend.dto;

import lombok.Data;

/**
 * What the owner pastes into Settings. Blank (or masked) means "leave what's
 * already stored alone", which is how a form that echoes secrets back avoids
 * overwriting a real key with bullet characters.
 */
@Data
public class UpdateRazorpaySettingsRequest {
    private String keyId;
    private String keySecret;
    private String webhookSecret;
}
