package com.gym.backend.integration.whatsapp.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class WhatsAppMessageRequest {

    @JsonProperty("messaging_product")
    private String messagingProduct;

    @JsonProperty("to")
    private String to;

    @JsonProperty("recipient")
    private Recipient recipient;

    @JsonProperty("message")
    private MessageContent message;

    @Data
    public static class Recipient {
        @JsonProperty("phone_number")
        private String phoneNumber;
    }

    @Data
    public static class MessageContent {
        @JsonProperty("text")
        private Text text;
    }

    @Data
    public static class Text {
        @JsonProperty("body")
        private String body;
    }
}