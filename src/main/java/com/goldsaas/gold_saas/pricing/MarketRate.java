package com.goldsaas.gold_saas.pricing;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "market_rates")
@Getter @Setter @NoArgsConstructor
public class MarketRate {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false) private MarketRateKind kind;

    @Column(nullable = false, updatable = false) private String currency;
    @Column(name = "quote_currency", updatable = false) private String quoteCurrency;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false) private GoldUnit unit;

    @Column(name = "rate_value", nullable = false, updatable = false, precision = 28, scale = 10)
    private BigDecimal value;

    @Column(nullable = false, updatable = false) private String source;
    @Column(name = "published_at", nullable = false, updatable = false) private Instant publishedAt;
    @Column(name = "valid_until", nullable = false, updatable = false) private Instant validUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false) private RateStatus status = RateStatus.PENDING;

    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "reviewed_by") private UUID reviewedBy;
    @Column(name = "reviewed_at") private Instant reviewedAt;

    @Version
    private Long version;
}