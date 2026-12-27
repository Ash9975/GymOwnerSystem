package com.gym.backend.integration.whatsapp.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Official WhatsApp Business Cloud API (Meta).
 *
 * Free tier covers roughly 1,000 service conversations a month, which is ample
 * for a single gym. Requires a Meta Business account and a verified app — the
 * credentials below come from the Meta developer dashboard.
 *
 * Note: Meta only delivers to numbers that have messaged you first unless the
 * template is pre-approved. For a gym's transactional notices this is normally
 * fine once the member has replied once; see the settings help text.
 */
@Slf4j
public class MetaWhatsAppProvider implements WhatsAppProvider {

    public static final String ID = "META";

    private final String apiUrl;
    private final String phoneNumberId;
    private final String accessToken;
    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public MetaWhatsAppProvider(String apiUrl, String phoneNumberId, String accessToken) {
        this.apiUrl = apiUrl;
        this.phoneNumberId = phoneNumberId;
        this.accessToken = accessToken;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "WhatsApp Business Cloud API (Meta)";
    }

    @Override
    public boolean isConfigured() {
        return notBlank(apiUrl) && notBlank(phoneNumberId) && notBlank(accessToken);
    }

    @Override
    public String send(String recipientPhone, String message) throws WhatsAppSendException {
        if (!isConfigured()) {
            throw new WhatsAppSendException("Meta WhatsApp is not configured (missing phone number ID or access token).");
        }

        String url = String.format("%s/%s/messages", stripTrailingSlash(apiUrl), phoneNumberId);

        // Meta's schema wants a flat "to" plus a typed message block — the
        // older nested "recipient" shape in WhatsAppMessageRequest is not what
        // the current API accepts, so the body is built explicitly here.
        Map<String, Object> body = Map.of(
                "messaging_product", "whatsapp",
                "to", normalize(recipientPhone),
                "type", "text",
                "text", Map.of("preview_url", false, "body", message)
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url, new HttpEntity<>(body, headers), String.class);

            JsonNode root = objectMapper.readTree(response.getBody() == null ? "{}" : response.getBody());
            JsonNode idNode = root.path("messages");
            if (idNode.isArray() && !idNode.isEmpty()) {
                return idNode.get(0).path("id").asText("unknown");
            }
            return root.path("message_id").asText("unknown");
        } catch (org.springframework.web.client.RestClientException e) {
            // Surface Meta's error text — "recipient is not on WhatsApp" is
            // actionable for the owner; a bare 400 is not.
            throw new WhatsAppSendException("Meta API rejected the message: " + rootCauseMessage(e), e);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new WhatsAppSendException("Meta API returned an unreadable response.", e);
        }
    }

    private static String rootCauseMessage(Throwable t) {
        Throwable current = t;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String msg = current.getMessage();
        return msg != null && !msg.isBlank() ? msg : t.getClass().getSimpleName();
    }

    /** Digits-only form of a phone number, shared with the other drivers. */
    public static String normalize(String phone) {
        // WhatsApp wants digits only; a leading "+" or spaces breaks delivery.
        return phone == null ? "" : phone.replaceAll("[^0-9]", "");
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String stripTrailingSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
