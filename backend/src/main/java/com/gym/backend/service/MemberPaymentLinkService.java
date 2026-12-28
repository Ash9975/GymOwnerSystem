package com.gym.backend.service;

import com.gym.backend.entity.Member;
import com.gym.backend.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * The link inside an expiry reminder: an unguessable token that opens the
 * member's own renewal page.
 *
 * <p>The token is random rather than derived from the member id because the
 * link leaves our hands — it lands in a WhatsApp thread and may be forwarded.
 * Guessable means a stranger could pull up anyone's name, plan and expiry by
 * walking a sequence; random means possession of the link is the only way in.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MemberPaymentLinkService {

    /** 24 bytes -> 32 URL-safe characters, comfortably inside varchar(64). */
    private static final int TOKEN_BYTES = 24;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final MemberRepository memberRepository;

    /** Frontend origin the printed QR and the WhatsApp links point at. */
    @Value("${app.public-base-url:http://localhost:5173}")
    private String publicBaseUrl;

    /**
     * This member's payment token, minting one the first time it is asked for.
     *
     * <p>Minted lazily rather than at member creation: most members never
     * receive a link, and generating secrets for rows nobody will use is
     * work with no upside.
     */
    @Transactional
    public String tokenFor(Member member) {
        String existing = member.getPaymentToken();
        if (existing != null && !existing.isBlank()) {
            return existing;
        }

        byte[] raw = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(raw);
        String token = ENCODER.encodeToString(raw);

        member.setPaymentToken(token);
        memberRepository.save(member);
        log.debug("Minted payment token for member {}", member.getId());
        return token;
    }

    /** The absolute URL a member taps to settle what they owe. */
    @Transactional
    public String linkFor(Member member) {
        return baseUrl() + "/pay/" + tokenFor(member);
    }

    /** True when this token belongs to a member. */
    public boolean isValid(String token) {
        return token != null && !token.isBlank()
                && memberRepository.findByPaymentToken(token).isPresent();
    }

    private String baseUrl() {
        String raw = publicBaseUrl != null ? publicBaseUrl.trim() : "";
        while (raw.endsWith("/")) {
            raw = raw.substring(0, raw.length() - 1);
        }
        return raw.isEmpty() ? "http://localhost:5173" : raw;
    }
}
