package com.goldsaas.gold_saas.purchase;

import com.goldsaas.gold_saas.pricing.CommissionMode;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PurchaseDtos {
    private PurchaseDtos() {}

    private static BigDecimal money(BigDecimal v, String currency) {
        return v == null ? null : v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP);
    }

    public record QuoteInput(
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 8, fraction = 4) BigDecimal weightGrams,
            @Min(1) @Max(24) Integer carats,
            @DecimalMin("1") @DecimalMax("1000") @Digits(integer = 4, fraction = 1) BigDecimal fineness,
            @Size(max = 100) String testMethod,
            @Size(max = 1000) String observations,
            @Pattern(regexp = "^[A-Z]{3}$") String payoutCurrency) {}

    public record CreatePurchaseRequest(@NotNull UUID customerId, @NotNull @Valid QuoteInput quote) {}

    public enum Decision { ACCEPTED, REFUSED }

    public record DecisionRequest(@NotNull Decision decision, @NotNull Integer quoteNo,
                                  AcceptanceMode mode, @Size(max = 200) String reference) {}

    public record LineRequest(
            @NotNull SettlementKind kind,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 6) BigDecimal amount,
            UUID beneficiaryId,
            UUID destinationBranchId) {}

    public record SettlementRequest(@NotEmpty @Size(max = 10) @Valid List<LineRequest> lines) {}

    public record CancelRequest(@NotBlank @Size(max = 500) String reason) {}

    public record QuoteDto(int quoteNo, QuoteStatus status, BigDecimal weightGrams, BigDecimal purity,
                           Integer carats, BigDecimal fineness, String testMethod, BigDecimal fineGoldGrams,
                           BigDecimal pricePerGramPure, String priceCurrency, BigDecimal grossInPriceCurrency,
                           BigDecimal fxRate, String payoutCurrency, BigDecimal grossValue,
                           BigDecimal commissionPercent, CommissionMode commissionMode, BigDecimal commissionAmount,
                           BigDecimal netPayable, BigDecimal feeToPay, Instant presentedAt, Instant expiresAt,
                           Instant decidedAt, AcceptanceMode acceptanceMode, String acceptanceReference,
                           String contentHash, UUID goldRateId, UUID fxRateId, UUID commissionPolicyId) {
        static QuoteDto from(GoldQuote q) {
            String payout = q.getPayoutCurrency();
            return new QuoteDto(q.getQuoteNo(), q.getStatus(), q.getWeightGrams(), q.getPurity(), q.getCarats(),
                    q.getFineness(), q.getTestMethod(), q.getFineGoldGrams(), q.getPricePerGramPure(),
                    q.getPriceCurrency(), money(q.getGrossInPriceCurrency(), q.getPriceCurrency()), q.getFxRate(),
                    payout, money(q.getGrossValue(), payout), q.getCommissionPercent(), q.getCommissionMode(),
                    money(q.getCommissionAmount(), payout), money(q.getNetPayable(), payout),
                    money(q.getFeeToPay(), payout), q.getPresentedAt(), q.getExpiresAt(), q.getDecidedAt(),
                    q.getAcceptanceMode(), q.getAcceptanceReference(), q.getContentHash(),
                    q.getGoldRateId(), q.getFxRateId(), q.getCommissionPolicyId());
        }
    }

    public record LineDto(UUID id, SettlementKind kind, BigDecimal amount, String currency,
                          UUID beneficiaryId, UUID destinationBranchId, LineStatus status, Instant paidAt) {
        static LineDto from(SettlementLine l) {
            return new LineDto(l.getId(), l.getKind(), money(l.getAmount(), l.getCurrency()), l.getCurrency(),
                    l.getBeneficiaryId(), l.getDestinationBranchId(), l.getStatus(), l.getPaidAt());
        }
    }

    public record PurchaseDto(UUID id, String reference, UUID branchId, UUID customerId, PurchaseStatus status,
                              Instant createdAt, int currentQuoteNo, List<QuoteDto> quotes,
                              List<LineDto> settlementLines) {}

    public record PurchaseSummary(UUID id, String reference, UUID branchId, UUID customerId,
                                  PurchaseStatus status, Instant createdAt) {
        static PurchaseSummary from(GoldPurchase p) {
            return new PurchaseSummary(p.getId(), p.getReference(), p.getBranchId(), p.getCustomerId(),
                    p.getStatus(), p.getCreatedAt());
        }
    }
}