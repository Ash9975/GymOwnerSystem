package com.gym.backend.service;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.gym.backend.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * The two halves of taking money through Razorpay from the join form:
 * creating an order the browser can check out against, and proving afterwards
 * that Razorpay really charged it.
 *
 * Written against Razorpay's REST API with the JDK's own HTTP client rather
 * than the razorpay-java SDK: this is two calls, and a payment SDK in the
 * dependency tree is a lot of supply chain for `POST /v1/orders`.
 *
 * No keys are configured yet in this deployment — everything here answers
 * "not configured" until the owner pastes the gym's own keys on the Settings
 * screen, which is why the join form asks the API before offering "Pay
 * online" at all. There is no environment fallback: a gym that has no keys
 * takes no money, rather than charging into a deployment-wide account.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayCheckoutService {

    private static final String ORDERS_URL = "https://api.razorpay.com/v1/orders";
    private static final String CURRENCY = "INR";
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final RazorpaySettingsService settingsService;

    /** A Razorpay order, already converted to the smallest currency unit. */
    public record CreatedOrder(String orderId, long amountPaise, String currency) {}

    public boolean isConfigured(UUID gymId) {
        return settingsService.isConfigured(gymId);
    }

    /** The publishable key the browser opens checkout with. */
    public String keyId(UUID gymId) {
        return settingsService.keyId(gymId);
    }

    /**
     * Create the order Razorpay's checkout will be pointed at.
     *
     * The amount comes from the plan the visitor picked and is computed here
     * rather than accepted from the browser — a client that could name its own
     * price could pay ₹1 for a yearly membership.
     */
    public CreatedOrder createOrder(UUID gymId, BigDecimal amount, String receipt) {
        if (!settingsService.isConfigured(gymId)) {
            throw new BadRequestException(
                    "Online payments are not set up yet. Add your Razorpay keys in Settings, or pay at the gym.");
        }

        long paise = amount.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();

        // Which key opens the order: with several gyms on one deployment the
        // only question asked after a failed checkout is "whose account did
        // that go to?", and the masked id answers it without putting a
        // credential in the log.
        log.info("Requesting a Razorpay order for gym {} using key {}",
                gymId, RazorpaySettingsService.mask(settingsService.keyId(gymId)));

        JsonObject body = new JsonObject();
        body.addProperty("amount", paise);
        body.addProperty("currency", CURRENCY);
        body.addProperty("receipt", receipt);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ORDERS_URL))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", basicAuth(gymId))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
                .build();

        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Razorpay order creation failed: HTTP {} {}", response.statusCode(), response.body());
                // Deliberately vague: the visitor must not see Razorpay's
                // error body, and "check your keys" is the actionable part.
                throw new BadRequestException(
                        "Could not start the online payment. The gym's Razorpay keys may be wrong.");
            }

            JsonObject json = GSON.fromJson(response.body(), JsonObject.class);
            String orderId = json.get("id").getAsString();
            log.info("Razorpay order {} created for gym {} ({} paise)", orderId, gymId, paise);
            return new CreatedOrder(orderId, paise, CURRENCY);
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            log.error("Could not reach Razorpay to create an order: {}", e.getMessage());
            throw new BadRequestException("Could not reach the payment provider. Check your connection and try again.");
        }
    }

    /**
     * Check the signature Razorpay hands back after checkout.
     *
     * HMAC-SHA256(order_id + "|" + payment_id) keyed with the secret, compared
     * in constant time. Anything else — including a missing secret — is a
     * failure: an unsigned "success" would let anyone mark their own join as
     * paid by posting three strings.
     */
    public boolean verifyPaymentSignature(UUID gymId, String orderId, String paymentId, String signature) {
        String secret = settingsService.keySecret(gymId);
        if (secret.isEmpty() || orderId == null || paymentId == null || signature == null) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8));

            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return constantTimeEquals(hex.toString(), signature.trim().toLowerCase());
        } catch (Exception e) {
            log.error("Could not verify the Razorpay signature: {}", e.getMessage());
            return false;
        }
    }

    private String basicAuth(UUID gymId) {
        String raw = settingsService.keyId(gymId) + ":" + settingsService.keySecret(gymId);
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean constantTimeEquals(String a, String b) {
        return java.security.MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
