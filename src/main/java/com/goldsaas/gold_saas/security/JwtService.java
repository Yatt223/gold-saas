package com.goldsaas.gold_saas.security;

import com.goldsaas.gold_saas.identity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
public class JwtService {
    private final SecretKey key;
    private final long expirationMinutes;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiration-minutes}") long expirationMinutes) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMinutes = expirationMinutes;
    }

    public String generate(User user) {
        List<String> authorities = new ArrayList<>();
        if (user.isMustChangePassword()) {
            // aucun autre droit tant que le mot de passe n'est pas changé
            authorities.add("PASSWORD_CHANGE_REQUIRED");
        } else {
            user.getRoles().forEach(r -> authorities.add("ROLE_" + r.getCode()));
            authorities.addAll(user.effectivePermissionCodes());
        }
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("companyId", user.getCompanyId() == null ? null : user.getCompanyId().toString())
                .claim("authorities", authorities)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expirationMinutes, ChronoUnit.MINUTES)))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public long expiresInSeconds() {
        return expirationMinutes * 60;
    }
}