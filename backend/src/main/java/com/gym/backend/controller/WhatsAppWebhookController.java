package com.gym.backend.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.backend.integration.whatsapp.model.WhatsAppWebhookRequest;
import com.gym.backend.service.WhatsAppCommandService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Meta's inbound webhook: the verification challenge, then every message
 * the owner sends the gym's WhatsApp number.
 *
 * <p>The POST handler never looks at a parsed object before proving who
 * sent it — the signature covers the raw bytes, so verification runs on
 * the body exactly as it arrived, and it fails closed: no app secret
 * configured means no webhook accepted, the same rule the Razorpay
 * webhook follows. A forged "paid rahul" must not be able to extend a
 * membership.
 */
@RestController
@RequestMapping("/api/webhook/whatsapp")
@RequiredArgsConstructor
@Slf4j
public class WhatsAppWebhookController {

    private final WhatsAppCommandService commandService;
    private final ObjectMapper objectMapper;

    /** Token Meta echoes back on the GET challenge — set it, don't ship a default. */
    @Value("${app.whatsapp.verify-token:}")
    private String verifyToken;

    /** Meta app secret; inbound X-Hub-Signature-256 is HMAC-SHA256 of the body with it. */
    @Value("${app.whatsapp.app-secret:}")
    private String appSecret;

    @GetMapping
    public ResponseEntity<String> verifyWebhook(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String token,
            @RequestParam("hub.challenge") String challenge) {

        if ("subscribe".equals(mode)
                && verifyToken != null && !verifyToken.isBlank()
                && constantTimeEquals(verifyToken, token)) {
            return ResponseEntity.ok(challenge);
        }
        log.warn("WhatsApp webhook verification rejected (mode={}, token set={})",
                mode, verifyToken != null && !verifyToken.isBlank());
        return ResponseEntity.badRequest().body("Verification failed");
    }

    @PostMapping
    public ResponseEntity<String> handleWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature256,
            @RequestHeader(value = "X-Hub-Signature", required = false) String signature) {

        String provided = signature256 != null && !signature256.isBlank()
                ? signature256 : signature;
        if (!verifySignature(rawBody, provided)) {
            return ResponseEntity.status(403).body("Invalid signature");
        }

        WhatsAppWebhookRequest request;
        try {
            request = objectMapper.readValue(rawBody, WhatsAppWebhookRequest.class);
        } catch (Exception e) {
            log.warn("Malformed WhatsApp webhook payload: {}", e.getMessage());
            return ResponseEntity.badRequest().body("Malformed payload");
        }

        try {
            dispatch(request);
            return ResponseEntity.ok("EVENT_RECEIVED");
        } catch (Exception e) {
            // Nothing was acknowledged — Meta retries, which is what we want
            // for a transient failure (DB hiccup), and the log has the trace.
            log.error("Error processing WhatsApp webhook", e);
            return ResponseEntity.status(500).body("Error processing webhook");
        }
    }

    private void dispatch(WhatsAppWebhookRequest request) {
        if (request.getEntry() == null) {
            return;
        }
        for (WhatsAppWebhookRequest.Entry entry : request.getEntry()) {
            if (entry.getChanges() == null) {
                continue;
            }
            for (WhatsAppWebhookRequest.Change change : entry.getChanges()) {
                WhatsAppWebhookRequest.Value value = change.getValue();
                if (value == null || value.getMessages() == null) {
                    continue; // delivery-status callbacks carry no message
                }
                for (WhatsAppWebhookRequest.Message message : value.getMessages()) {
                    String from = message.getFrom();
                    String type = message.getType();
                    String text = "text".equals(type) && message.getText() != null
                            ? message.getText().getBody()
                            : null;
                    // Non-text from the owner (image, voice) falls through to
                    // the help reply; the unauthorized check lives inside.
                    commandService.handle(from, text);
                }
            }
        }
    }

    /**
     * HMAC-SHA256 of the raw body, hex, compared constant-time.
     * Fails closed: no secret configured refuses every delivery.
     */
    private boolean verifySignature(String rawBody, String provided) {
        if (appSecret == null || appSecret.isBlank()) {
            log.error("Refusing WhatsApp webhook: no app secret configured. "
                    + "Set WHATSAPP_APP_SECRET (app.whatsapp.app-secret).");
            return false;
        }
        if (provided == null || provided.isBlank()) {
            return false;
        }
        String expected = hmacSha256Hex(appSecret,
                rawBody != null ? rawBody : "");
        String given = provided.startsWith("sha256=")
                ? provided.substring("sha256=".length())
                : provided;
        return constantTimeEquals(expected, given.toLowerCase(Locale.ROOT));
    }

    private static String hmacSha256Hex(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            // JCE always has HmacSHA256 — reaching here means something is
            // profoundly wrong with the JVM, and failing closed is correct.
            throw new IllegalStateException("Could not compute HMAC", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
