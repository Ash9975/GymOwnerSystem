package com.gym.backend.integration.whatsapp.provider;

import com.gym.backend.dto.WhatsAppProviderInfoDTO;
import com.gym.backend.dto.WhatsAppSettingsDTO;
import com.gym.backend.exception.CredentialUnavailableException;
import com.gym.backend.service.GymSettingService;
import com.gym.backend.security.CredentialCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Reads the owner's WhatsApp choices out of gym_settings and builds the
 * matching driver.
 *
 * <p>Credentials live in the database rather than application.yml on purpose: the
 * owner flips drivers and pastes tokens from the phone, without a redeploy.
 *
 * <p>Two kinds of credential, deliberately different:
 * <ul>
 *   <li>The <b>shared sender</b> — the Meta app credentials in the
 *       environment — is the intended sender for every gym on this
 *       deployment. It is read straight from configuration and is what a gym
 *       with no token of its own falls back to.</li>
 *   <li>A <b>per-gym override</b> — a token this gym pasted on its own
 *       settings screen — is stored encrypted and wins over the shared
 *       sender. Once such a row exists it is decrypted here and nowhere
 *       else; if the master key is missing or wrong the send fails closed
 *       rather than quietly dropping back to the shared account.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WhatsAppProviderFactory {

    public static final String KEY_PROVIDER = "whatsapp_provider";
    public static final String KEY_META_TOKEN = "whatsapp_meta_access_token";
    public static final String KEY_META_PHONE_ID = "whatsapp_meta_phone_number_id";
    public static final String KEY_META_BUSINESS_ID = "whatsapp_meta_business_account_id";
    public static final String KEY_TWILIO_SID = "whatsapp_twilio_account_sid";
    public static final String KEY_TWILIO_TOKEN = "whatsapp_twilio_auth_token";
    public static final String KEY_TWILIO_FROM = "whatsapp_twilio_from_number";

    private final GymSettingService gymSettings;
    private final CredentialCipher cipher;

    @Value("${app.whatsapp.api-url:https://graph.facebook.com/v19.0}")
    private String defaultApiUrl;

    @Value("${app.whatsapp.access-token:}")
    private String defaultAccessToken;

    @Value("${app.whatsapp.phone-number-id:}")
    private String defaultPhoneNumberId;

    @Value("${app.whatsapp.business-account-id:}")
    private String defaultBusinessAccountId;

    /** Every driver we can offer, in the order the settings page shows them. */
    public List<WhatsAppProviderInfoDTO> availableProviders() {
        return List.of(
                WhatsAppProviderInfoDTO.builder()
                        .id(WaLinkProvider.ID)
                        .name("WhatsApp deep link (tap to send)")
                        .description("Free, no account needed. Opens WhatsApp with the message ready — you tap send.")
                        .build(),
                WhatsAppProviderInfoDTO.builder()
                        .id(MetaWhatsAppProvider.ID)
                        .name("WhatsApp Business Cloud API (Meta)")
                        .description("Official API, ~1000 free conversations/month. Needs Meta business verification.")
                        .build(),
                WhatsAppProviderInfoDTO.builder()
                        .id(TwilioWhatsAppProvider.ID)
                        .name("Twilio WhatsApp")
                        .description("Fast to set up, pay per message. Good while Meta verification is pending.")
                        .build()
        );
    }

    /** The driver for this gym, falling back to the deep link so sending never hard-fails. */
    public WhatsAppProvider resolve(UUID gymId) {
        String choice = gymId == null ? null : readSetting(gymId, KEY_PROVIDER, null);

        WhatsAppProvider provider = buildProvider(gymId, choice);

        // A driver that looks selected but has no credentials must not silently
        // pretend to send — downgrade to the link so the owner still has a way
        // to reach the member, and log why.
        if (gymId != null && !provider.isConfigured() && !(provider instanceof WaLinkProvider)) {
            log.warn("WhatsApp provider {} is selected for gym {} but not configured; "
                    + "falling back to deep link.", provider.id(), gymId);
            return new WaLinkProvider();
        }
        return provider;
    }

    /**
     * The driver exactly as configured, with no safety downgrade.
     *
     * resolve() quietly swaps an unconfigured driver for the deep link so
     * sending never hard-fails — which is right for delivery but wrong for the
     * settings screen, where reporting "configured" for a Meta selection with
     * no token would show a green tick over a driver that cannot send. The
     * settings page uses this method instead.
     *
     * @param choice the raw stored choice; null/blank means the deep link
     */
    public WhatsAppProvider buildProvider(UUID gymId, String choice) {
        // No gym context — the webhook replying to whoever messaged the gym
        // only has a phone number. Honour whatever application.yml carries
        // rather than forcing the deep link on a deployment that configured a
        // real API.
        if (gymId == null) {
            if (notBlank(defaultPhoneNumberId) && notBlank(defaultAccessToken)) {
                return new MetaWhatsAppProvider(defaultApiUrl, defaultPhoneNumberId, defaultAccessToken);
            }
            return new WaLinkProvider();
        }

        String selected = choice == null || choice.isBlank()
                ? WaLinkProvider.ID
                : choice.toUpperCase();

        return switch (selected) {
            case MetaWhatsAppProvider.ID -> new MetaWhatsAppProvider(
                    defaultApiUrl,
                    orDefault(readSetting(gymId, KEY_META_PHONE_ID, null), defaultPhoneNumberId),
                    // Per-gym token when this gym has one, the shared sender
                    // when it does not. secretSetting() decrypts the stored
                    // row and fails closed on a bad key, so a gym that did
                    // configure its own token can never be silently routed
                    // through the shared account instead.
                    orDefault(secretSetting(gymId, KEY_META_TOKEN), defaultAccessToken)
            );
            case TwilioWhatsAppProvider.ID -> new TwilioWhatsAppProvider(
                    readSetting(gymId, KEY_TWILIO_SID, ""),
                    orDefault(secretSetting(gymId, KEY_TWILIO_TOKEN), ""),
                    readSetting(gymId, KEY_TWILIO_FROM, "")
            );
            default -> new WaLinkProvider();
        };
    }

    public String readSetting(UUID gymId, String key, String fallback) {
        return gymSettings.read(gymId, key, fallback);
    }

    /**
     * A stored credential, decrypted. Null when the gym has no row of its
     * own (so the caller can fall back to the shared sender); a hard error
     * when it has one that cannot be read.
     */
    private String secretSetting(UUID gymId, String key) {
        String stored = gymSettings.read(gymId, key, null);
        if (stored == null || stored.isBlank()) {
            return null;
        }
        return cipher.decrypt(stored);
    }

    /**
     * How a stored credential looks on the settings screen: first four and
     * last four of the plaintext when it can be decrypted, plain bullets
     * when it cannot, and the masked shared-sender token when this gym has
     * no token of its own. Never throws — the display path stays up while
     * the credential itself fails closed at the point of use.
     */
    private String maskedSetting(UUID gymId, String key, String sharedSenderFallback) {
        String stored = gymSettings.read(gymId, key, null);
        if (stored == null || stored.isBlank()) {
            return mask(sharedSenderFallback);
        }
        return cipher.maskForDisplay(stored);
    }

    /**
     * Save one setting, creating the row if it doesn't exist yet. The
     * update-then-insert dance lives in GymSettingService, which the Razorpay
     * settings share.
     */
    public void writeSetting(UUID gymId, String key, String value, String description) {
        gymSettings.write(gymId, key, value, description);
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /**
     * Everything the settings page needs to render the WhatsApp card.
     *
     * Returns the typed DTO directly rather than a Map: an untyped map forced
     * the controller into casts that didn't match the payload at runtime, and
     * Jackson then refused to write it (500 on the settings screen).
     */
    public WhatsAppSettingsDTO describe(UUID gymId) {
        // Report the driver the owner actually picked and whether *it* can
        // send — not the fallback resolve() would silently substitute.
        String choice = readSetting(gymId, KEY_PROVIDER, WaLinkProvider.ID);
        String selectedId;
        boolean configured;
        try {
            WhatsAppProvider selected = buildProvider(gymId, choice);
            selectedId = selected.id();
            configured = selected.isConfigured();
        } catch (CredentialUnavailableException e) {
            // The gym's own token is stored but unreadable (master key
            // missing or wrong). The settings screen must still render —
            // showing the driver as selected but NOT configured — while
            // every actual send of that token fails closed.
            log.error("Cannot read gym {}'s stored WhatsApp credential: {}", gymId, e.getMessage());
            selectedId = choice == null || choice.isBlank()
                    ? WaLinkProvider.ID : choice.toUpperCase();
            configured = false;
        }

        return WhatsAppSettingsDTO.builder()
                .selected(selectedId)
                .configured(configured)
                .providers(availableProviders())
                .metaAccessToken(maskedSetting(gymId, KEY_META_TOKEN, defaultAccessToken))
                .metaPhoneNumberId(readSetting(gymId, KEY_META_PHONE_ID, defaultPhoneNumberId))
                .metaBusinessAccountId(readSetting(gymId, KEY_META_BUSINESS_ID, defaultBusinessAccountId))
                .twilioAccountSid(mask(readSetting(gymId, KEY_TWILIO_SID, "")))
                .twilioAuthToken(maskedSetting(gymId, KEY_TWILIO_TOKEN, ""))
                .twilioFromNumber(readSetting(gymId, KEY_TWILIO_FROM, ""))
                .build();
    }

    /**
     * Never echo a full secret back to the browser — a token that has been
     * displayed once is a token that ends up in a screenshot.
     */
    static String mask(String secret) {
        if (secret == null || secret.isBlank()) {
            return "";
        }
        if (secret.length() <= 8) {
            return "••••••••";
        }
        return secret.substring(0, 4) + "••••••••" + secret.substring(secret.length() - 4);
    }
}
