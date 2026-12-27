package com.gym.backend.integration.whatsapp.provider;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Twilio's WhatsApp channel.
 *
 * Chosen when the owner wants messages flowing the same day without waiting on
 * Meta's business verification — Twilio approves a sandbox number immediately,
 * at the cost of per-message pricing and a sandbox that expires every 24 hours
 * until the production sender is approved.
 */
@Slf4j
public class TwilioWhatsAppProvider implements WhatsAppProvider {

    public static final String ID = "TWILIO";

    private static final String SANDBOX_PREFIX = "whatsapp:";

    private final String accountSid;
    private final String authToken;
    private final String fromNumber;
    private final RestTemplate restTemplate = new RestTemplate();

    public TwilioWhatsAppProvider(String accountSid, String authToken, String fromNumber) {
        this.accountSid = accountSid;
        this.authToken = authToken;
        this.fromNumber = fromNumber;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Twilio WhatsApp";
    }

    @Override
    public boolean isConfigured() {
        return notBlank(accountSid) && notBlank(authToken) && notBlank(fromNumber);
    }

    @Override
    public String send(String recipientPhone, String message) throws WhatsAppSendException {
        if (!isConfigured()) {
            throw new WhatsAppSendException("Twilio is not configured (missing account SID, auth token or sender number).");
        }

        String url = String.format(
                "https://api.twilio.com/2010-04-01/Accounts/%s/Messages.json", accountSid);

        // Twilio addresses both ends with the whatsapp: prefix.
        String to = SANDBOX_PREFIX + MetaWhatsAppProvider.normalize(recipientPhone);
        String from = fromNumber.startsWith(SANDBOX_PREFIX) ? fromNumber : SANDBOX_PREFIX + fromNumber;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        String basic = Base64.getEncoder().encodeToString(
                (accountSid + ":" + authToken).getBytes(StandardCharsets.UTF_8));
        headers.set("Authorization", "Basic " + basic);

        String form = "To=" + encode(to) + "&From=" + encode(from) + "&Body=" + encode(message);

        try {
            restTemplate.postForEntity(url, new HttpEntity<>(form, headers), String.class);
            // Twilio echoes the SID in the body; we don't parse it because a
            // successful 201 is enough to log the send as done.
            return "twilio-" + System.currentTimeMillis();
        } catch (org.springframework.web.client.RestClientException e) {
            throw new WhatsAppSendException("Twilio rejected the message: " + e.getMessage(), e);
        }
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
