package com.goldsaas.gold_saas.pricing;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PricingDtos {
    private PricingDtos() {}

    public record MarketRateRequest(
            @NotNull MarketRateKind kind,
            @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
            @Pattern(regexp = "^[A-Z]{3}$") String quoteCurrency,   // change uniquement
            GoldUnit unit,                                          // or uniquement
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 10) BigDecimal value,
            @NotBlank @Size(max = 200) String source,
            @NotNull Instant publishedAt,
            @NotNull Instant validUntil) {}

    public record ReviewRequest(@NotNull RateStatus decision) {}

    public record MarketRateDto(UUID id, MarketRateKind kind, String currency, String quoteCurrency, GoldUnit unit,
                                BigDecimal value, String source, Instant publishedAt, Instant validUntil,
                                RateStatus status, UUID createdBy, UUID reviewedBy) {
        static MarketRateDto from(MarketRate m) {
            return new MarketRateDto(m.getId(), m.getKind(), m.getCurrency(), m.getQuoteCurrency(), m.getUnit(),
                    m.getValue(), m.getSource(), m.getPublishedAt(), m.getValidUntil(), m.getStatus(),
                    m.getCreatedBy(), m.getReviewedBy());
        }
    }

    public record CommissionPolicyRequest(
            UUID branchId,                                          // absent = politique de l'entreprise
            @NotNull ServiceType serviceType,
            @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 4) BigDecimal ratePercent,
            @NotNull CommissionMode mode,
            Instant validFrom) {}                                   // absent = maintenant

    public record CommissionPolicyDto(UUID id, UUID branchId, ServiceType serviceType, BigDecimal ratePercent,
                                      CommissionMode mode, Instant validFrom) {
        static CommissionPolicyDto from(CommissionPolicy p) {
            return new CommissionPolicyDto(p.getId(), p.getBranchId(), p.getServiceType(), p.getRatePercent(),
                    p.getMode(), p.getValidFrom());
        }
    }

    public record SimulationRequest(
            @NotNull UUID branchId,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 4) BigDecimal weightGrams,
            @Min(1) @Max(24) Integer carats,                        // soit carats...
            @DecimalMin("1") @DecimalMax("1000") @Digits(integer = 4, fraction = 1) BigDecimal fineness, // ...soit titre en millièmes
            @Pattern(regexp = "^[A-Z]{3}$") String payoutCurrency) {}

    public record SimulationResponse(GoldValuation.Result valuation, BigDecimal purityUsed,
                                     UUID goldQuoteId, UUID fxRateId, UUID commissionPolicyId, Instant computedAt) {}
}