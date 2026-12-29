package com.gym.backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.UUID;

@Component
@Slf4j
public class JwtTokenProvider {

    /** How the session was established; lets endpoints refuse PIN sessions for credential changes. */
    public static final String AUTH_METHOD_CLAIM = "auth_method";
    public static final String AUTH_METHOD_PASSWORD = "password";
    public static final String AUTH_METHOD_PIN = "pin";

    /** A PIN session is a desk-tablet unlock: never longer than 12 hours, whatever jwt.expirationMs says. */
    public static final long PIN_TOKEN_MAX_MS = 12 * 60 * 60 * 1000L;

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.expirationMs}")
    private long validityInMilliseconds;

    private Key signingKey;

    @PostConstruct
    protected void init() {
        // Treat the configured secret as raw text (not base64).
        // HS256 requires a key of at least 32 bytes.
        this.signingKey = Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8));
    }

    public String createToken(UUID ownerId) {
        return createToken(ownerId, AUTH_METHOD_PASSWORD);
    }

    public String createToken(UUID ownerId, String authMethod) {
        Date now = new Date();
        Date validity = new Date(now.getTime() + getValidityMs(authMethod));

        return Jwts.builder()
                .setSubject(ownerId.toString())
                .setIssuedAt(now)
                .setExpiration(validity)
                .claim(AUTH_METHOD_CLAIM, authMethod)
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();
    }

    /** Token lifetime for an auth method: PIN sessions are capped at 12 hours. */
    public long getValidityMs(String authMethod) {
        return AUTH_METHOD_PIN.equals(authMethod)
                ? Math.min(validityInMilliseconds, PIN_TOKEN_MAX_MS)
                : validityInMilliseconds;
    }

    /**
     * How this token's session was established. Tokens issued before the
     * claim existed are password sessions (only password login ever ran
     * without it), so a missing claim never downgrades anything.
     */
    public String getAuthMethod(String token) {
        Claims claims = Jwts.parser()
                .setSigningKey(signingKey)
                .parseClaimsJws(token)
                .getBody();
        String authMethod = claims.get(AUTH_METHOD_CLAIM, String.class);
        return authMethod != null ? authMethod : AUTH_METHOD_PASSWORD;
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser().setSigningKey(signingKey).parseClaimsJws(token);
            return true;
        } catch (MalformedJwtException e) {
            log.error("Invalid JWT token: {}", e.getMessage());
        } catch (UnsupportedJwtException e) {
            log.error("Unsupported JWT token: {}", e.getMessage());
        } catch (IllegalArgumentException e) {
            log.error("JWT claims string is empty: {}", e.getMessage());
        } catch (Exception e) {
            log.error("JWT token validation error: {}", e.getMessage());
        }
        return false;
    }

    public UUID getOwnerIdFromToken(String token) {
        Claims claims = Jwts.parser()
                .setSigningKey(signingKey)
                .parseClaimsJws(token)
                .getBody();
        return UUID.fromString(claims.getSubject());
    }
}