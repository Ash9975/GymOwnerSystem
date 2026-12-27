package com.gym.backend.integration.whatsapp.provider;

import lombok.extern.slf4j.Slf4j;

/**
 * WhatsApp deep link — no account, no API, no cost.
 *
 * Returns a wa.me URL pre-filled with the message instead of sending it. The
 * owner taps "Open WhatsApp" and hits send themselves. This is the fallback
 * that always works: useful on day one before Meta verification lands, and as a
 * safety net when the paid APIs are down or out of credit.
 *
 * It is deliberately honest about what it is — send() never claims a message
 * went out, it hands back the link and the caller records status PENDING_TAP.
 */
@Slf4j
public class WaLinkProvider implements WhatsAppProvider {

    public static final String ID = "WALINK";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "WhatsApp deep link (tap to send)";
    }

    @Override
    public boolean isConfigured() {
        // Needs nothing at all.
        return true;
    }

    @Override
    public String send(String recipientPhone, String message) {
        return buildLink(recipientPhone, message);
    }

    /** The wa.me URL for a given recipient and body. */
    public static String buildLink(String recipientPhone, String message) {
        String phone = MetaWhatsAppProvider.normalize(recipientPhone);
        String text = urlEncode(message == null ? "" : message);
        return "https://wa.me/" + phone + "?text=" + text;
    }

    private static String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            // URLEncoder with a Charset overload doesn't throw, but if a future
            // JDK changes that, a broken link beats a 500.
            return value.replace(" ", "%20");
        }
    }
}
