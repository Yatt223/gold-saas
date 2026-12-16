package com.goldsaas.gold_saas.identity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
@Getter @Setter @NoArgsConstructor
public class RefreshToken {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false) private UUID userId;
    @Column(name = "family_id", nullable = false, updatable = false) private UUID familyId;
    @Column(name = "token_hash", nullable = false, updatable = false) private String tokenHash;
    @Column(name = "issued_at", nullable = false, updatable = false) private Instant issuedAt;
    @Column(name = "expires_at", nullable = false, updatable = false) private Instant expiresAt;
    @Column(name = "family_started_at", nullable = false, updatable = false) private Instant familyStartedAt;
    @Column(name = "used_at") private Instant usedAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "user_agent", updatable = false) private String userAgent;
    @Column(updatable = false) private String ip;
}