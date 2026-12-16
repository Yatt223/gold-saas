package com.goldsaas.gold_saas.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RefreshTokenService {
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Deux onglets qui renouvellent en même temps : le second est refusé sans révoquer la session. */
    private static final Duration REUSE_GRACE = Duration.ofSeconds(10);

    private final RefreshTokenRepository tokens;
    private final Duration ttl;
    private final Duration sessionMax;

    public RefreshTokenService(RefreshTokenRepository tokens,
                               @Value("${app.auth.refresh-ttl-hours:12}") long ttlHours,
                               @Value("${app.auth.session-max-hours:24}") long sessionMaxHours) {
        this.tokens = tokens;
        this.ttl = Duration.ofHours(ttlHours);
        this.sessionMax = Duration.ofHours(sessionMaxHours);
    }

    public record Issued(String raw, Instant expiresAt) {}

    public record Rotation(UUID userId, UUID familyId, String raw, Instant expiresAt) {}

    /** Rejeu tardif d'un jeton déjà consommé : la session entière a été révoquée. */
    public static class ReuseDetected extends ResponseStatusException {
        private final UUID userId;

        ReuseDetected(UUID userId) {
            super(HttpStatus.UNAUTHORIZED, "Session invalide");
            this.userId = userId;
        }

        public UUID getUserId() { return userId; }
    }

    public Issued start(UUID userId, ClientInfo client, Instant now) {
        return create(userId, UUID.randomUUID(), now, now, client);
    }

    public Rotation rotate(String raw, ClientInfo client, Instant now) {
        if (raw == null || raw.isBlank() || raw.length() > 200) throw unauthorized();
        RefreshToken t = tokens.findForUpdate(hash(raw)).orElseThrow(RefreshTokenService::unauthorized);

        if (t.getRevokedAt() != null) throw unauthorized();
        if (t.getUsedAt() != null) {
            if (t.getUsedAt().isAfter(now.minus(REUSE_GRACE))) throw unauthorized();
            tokens.revokeFamily(t.getFamilyId(), now);
            throw new ReuseDetected(t.getUserId());
        }
        if (!t.getExpiresAt().isAfter(now)) throw unauthorized();

        t.setUsedAt(now);
        tokens.save(t);

        Issued next = create(t.getUserId(), t.getFamilyId(), t.getFamilyStartedAt(), now, client);
        return new Rotation(t.getUserId(), t.getFamilyId(), next.raw(), next.expiresAt());
    }

    public void revokeFamilyOf(String raw, Instant now) {
        if (raw == null || raw.isBlank() || raw.length() > 200) return;
        tokens.findByTokenHash(hash(raw)).ifPresent(t -> tokens.revokeFamily(t.getFamilyId(), now));
    }

    public void revokeFamily(UUID familyId, Instant now) {
        tokens.revokeFamily(familyId, now);
    }

    public void revokeAll(UUID userId, Instant now) {
        tokens.revokeAllForUser(userId, now);
    }

    public static String hash(String raw) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Issued create(UUID userId, UUID familyId, Instant familyStarted, Instant now, ClientInfo client) {
        Instant byTtl = now.plus(ttl);
        Instant byFamily = familyStarted.plus(sessionMax);
        Instant expires = byTtl.isBefore(byFamily) ? byTtl : byFamily;
        if (!expires.isAfter(now)) throw unauthorized();          // durée maximale de session atteinte

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken t = new RefreshToken();
        t.setUserId(userId);
        t.setFamilyId(familyId);
        t.setTokenHash(hash(raw));
        t.setIssuedAt(now);
        t.setExpiresAt(expires);
        t.setFamilyStartedAt(familyStarted);
        if (client != null) {
            t.setUserAgent(client.userAgent());
            t.setIp(client.ip());
        }
        tokens.save(t);
        return new Issued(raw, expires);
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session invalide");
    }
}