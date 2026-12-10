package com.goldsaas.gold_saas.purchase;

import com.goldsaas.gold_saas.pricing.CommissionMode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gold_quotes")
@Getter @Setter @NoArgsConstructor
public class GoldQuote {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "purchase_id", nullable = false, updatable = false) private UUID purchaseId;
    @Column(name = "quote_no", nullable = false, updatable = false) private int quoteNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false) private QuoteStatus status;

    // --- évaluation ---
    @Column(name = "weight_grams", nullable = false, updatable = false) private BigDecimal weightGrams;
    @Column(updatable = false) private Integer carats;
    @Column(updatable = false) private BigDecimal fineness;
    @Column(nullable = false, updatable = false) private BigDecimal purity;
    @Column(name = "test_method", updatable = false) private String testMethod;
    @Column(updatable = false) private String observations;

    // --- valorisation figée ---
    @Column(name = "fine_gold_grams", nullable = false, updatable = false) private BigDecimal fineGoldGrams;
    @Column(name = "price_per_gram_pure", nullable = false, updatable = false) private BigDecimal pricePerGramPure;
    @Column(name = "price_currency", nullable = false, updatable = false) private String priceCurrency;
    @Column(name = "gross_in_price_currency", nullable = false, updatable = false) private BigDecimal grossInPriceCurrency;
    @Column(name = "fx_rate", updatable = false) private BigDecimal fxRate;
    @Column(name = "payout_currency", nullable = false, updatable = false) private String payoutCurrency;
    @Column(name = "gross_value", nullable = false, updatable = false) private BigDecimal grossValue;
    @Column(name = "commission_percent", nullable = false, updatable = false) private BigDecimal commissionPercent;

    @Enumerated(EnumType.STRING)
    @Column(name = "commission_mode", nullable = false, updatable = false) private CommissionMode commissionMode;

    @Column(name = "commission_amount", nullable = false, updatable = false) private BigDecimal commissionAmount;
    @Column(name = "net_payable", nullable = false, updatable = false) private BigDecimal netPayable;
    @Column(name = "fee_to_pay", nullable = false, updatable = false) private BigDecimal feeToPay;

    // --- références exactes utilisées ---
    @Column(name = "gold_rate_id", nullable = false, updatable = false) private UUID goldRateId;
    @Column(name = "fx_rate_id", updatable = false) private UUID fxRateId;
    @Column(name = "commission_policy_id", nullable = false, updatable = false) private UUID commissionPolicyId;
    @Column(name = "content_hash", nullable = false, updatable = false) private String contentHash;

    // --- présentation et décision ---
    @Column(name = "presented_by", nullable = false, updatable = false) private UUID presentedBy;
    @Column(name = "presented_at", nullable = false, updatable = false) private Instant presentedAt;
    @Column(name = "expires_at", nullable = false, updatable = false) private Instant expiresAt;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_recorded_by") private UUID decisionRecordedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "acceptance_mode") private AcceptanceMode acceptanceMode;

    @Column(name = "acceptance_reference") private String acceptanceReference;
}