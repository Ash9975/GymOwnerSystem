package com.gym.backend.integration.whatsapp.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
public class WhatsAppWebhookRequest {

    @JsonProperty("object")
    private String object;

    @JsonProperty("entry")
    private List<Entry> entry;

    @Data
    public static class Entry {
        @JsonProperty("id")
        private String id;

        @JsonProperty("changes")
        private List<Change> changes;
    }

    @Data
    public static class Change {
        @JsonProperty("value")
        private Value value;

        @JsonProperty("field")
        private String field;
    }

    @Data
    public static class Value {
        @JsonProperty("messaging_product")
        private String messagingProduct;

        @JsonProperty("metadata")
        private Metadata metadata;

        @JsonProperty("contacts")
        private List<Contact> contacts;

        @JsonProperty("messages")
        private List<Message> messages;
    }

    @Data
    public static class Metadata {
        @JsonProperty("display_phone_number")
        private String displayPhoneNumber;

        @JsonProperty("phone_number_id")
        private String phoneNumberId;
    }

    @Data
    public static class Contact {
        @JsonProperty("profile")
        private Profile profile;

        @JsonProperty("wa_id")
        private String waId;
    }

    /**
     * One inbound message. Meta puts {@code type} and its payload ({@code text},
     * {@code image}, …) flat on this object — there is no nested "message"
     * wrapper — so anything reading the old nested shape found null and the
     * webhook silently acknowledged without processing.
     */
    @Data
    public static class Message {
        @JsonProperty("id")
        private String id;

        @JsonProperty("from")
        private String from;

        @JsonProperty("timestamp")
        private String timestamp;

        @JsonProperty("type")
        private String type;

        @JsonProperty("text")
        private TextContent text;

        @JsonProperty("template")
        private TemplateContent template;

        @JsonProperty("statuses")
        private List<Status> statuses;
    }

    @Data
    public static class TextContent {
        @JsonProperty("body")
        private String body;
    }

    @Data
    public static class TemplateContent {
        @JsonProperty("name")
        private String name;

        @JsonProperty("language")
        private Language language;
    }

    @Data
    public static class Language {
        @JsonProperty("code")
        private String code;
    }

    @Data
    public static class Status {
        @JsonProperty("id")
        private String id;

        @JsonProperty("status")
        private String status;

        @JsonProperty("timestamp")
        private String timestamp;

        @JsonProperty("recipient_id")
        private String recipientId;

        @JsonProperty("errors")
        private List<Error> errors;
    }

    @Data
    public static class Error {
        @JsonProperty("code")
        private int code;

        @JsonProperty("title")
        private String title;

        @JsonProperty("message")
        private String message;
    }

    @Data
    public static class Profile {
        @JsonProperty("name")
        private String name;
    }
}