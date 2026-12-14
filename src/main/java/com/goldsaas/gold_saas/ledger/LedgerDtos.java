package com.goldsaas.gold_saas.ledger;

import com.goldsaas.gold_saas.pricing.CurrencyRules;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

public final class LedgerDtos {
    private LedgerDtos() {}

    static BigDecimal money(BigDecimal v, String currency) {
        return v == null ? null : v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP);
    }

    static BigDecimal grams(BigDecimal v) {
        return v == null ? null : v.setScale(4, RoundingMode.HALF_UP);
    }

    public record CashMovementRequest(
            @NotNull UUID branchId,
            @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
            @NotNull CashMovementType type,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 6) BigDecimal amount,
            @NotBlank @Size(max = 500) String reason) {}

    public record CashCountRequest(
            @NotNull UUID branchId,
            @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
            @NotNull @DecimalMin("0") @Digits(integer = 18, fraction = 6) BigDecimal countedAmount,
            @Size(max = 500) String note) {}

    public record CashBalanceDto(UUID branchId, String branchName, String currency, BigDecimal balance) {
        static CashBalanceDto of(CashBalance b, String branchName) {
            return new CashBalanceDto(b.branchId(), branchName, b.currency(), money(b.balance(), b.currency()));
        }
    }

    public record CashEntryDto(UUID id, UUID branchId, String currency, LedgerDirection direction, BigDecimal amount,
                               CashEntryType entryType, String sourceType, UUID sourceId, UUID reversalOf,
                               String reason, UUID createdBy, Instant createdAt) {
        static CashEntryDto from(CashEntry e) {
            return new CashEntryDto(e.getId(), e.getBranchId(), e.getCurrency(), e.getDirection(),
                    money(e.getAmount(), e.getCurrency()), e.getEntryType(), e.getSourceType(), e.getSourceId(),
                    e.getReversalOf(), e.getReason(), e.getCreatedBy(), e.getCreatedAt());
        }
    }

    public record CashCountDto(UUID id, UUID branchId, String currency, BigDecimal expectedAmount,
                               BigDecimal countedAmount, BigDecimal variance, UUID adjustmentEntryId,
                               Instant createdAt) {
        static CashCountDto of(CashCount c, UUID adjustmentEntryId) {
            String ccy = c.getCurrency();
            return new CashCountDto(c.getId(), c.getBranchId(), ccy, money(c.getExpectedAmount(), ccy),
                    money(c.getCountedAmount(), ccy), money(c.getVariance(), ccy), adjustmentEntryId, c.getCreatedAt());
        }
    }

    public record DispatchRequest(
            @NotNull UUID branchId,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 4) BigDecimal weightGrams,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 4) BigDecimal fineGrams,
            @NotBlank @Size(max = 500) String reason) {}

    public record StockBalanceDto(UUID branchId, String branchName, BigDecimal weightGrams, BigDecimal fineGrams) {
        static StockBalanceDto of(StockBalance b, String branchName) {
            return new StockBalanceDto(b.branchId(), branchName, grams(b.weightGrams()), grams(b.fineGrams()));
        }
    }

    public record StockEntryDto(UUID id, UUID branchId, LedgerDirection direction, BigDecimal weightGrams,
                                BigDecimal fineGrams, StockEntryType entryType, String sourceType, UUID sourceId,
                                UUID reversalOf, String reason, UUID createdBy, Instant createdAt) {
        static StockEntryDto from(GoldStockEntry e) {
            return new StockEntryDto(e.getId(), e.getBranchId(), e.getDirection(), grams(e.getWeightGrams()),
                    grams(e.getFineGrams()), e.getEntryType(), e.getSourceType(), e.getSourceId(),
                    e.getReversalOf(), e.getReason(), e.getCreatedBy(), e.getCreatedAt());
        }
    }
}