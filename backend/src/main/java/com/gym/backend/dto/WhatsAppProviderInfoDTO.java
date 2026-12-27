package com.gym.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One selectable WhatsApp driver, as shown on the settings screen. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WhatsAppProviderInfoDTO {

    private String id;
    private String name;
    private String description;
}
