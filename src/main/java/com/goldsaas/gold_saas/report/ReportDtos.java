package com.goldsaas.gold_saas.report;

import com.goldsaas.gold_saas.pricing.CurrencyRules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {
    private ReportDtos() {}

    static BigDecimal money(BigDecimal v, String currency) {
        return v == null ? null : v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP);
    }

    static BigDecimal grams(BigDecimal v) {
        return v == null ? null : v.setScale(4, RoundingMode.HALF_UP);
    }

    // ---- activité ----
    public record PurchaseActivity(UUID branchId, String branchName, String currency, long count,
                                   BigDecimal gross, BigDecimal commission, BigDecimal net) {}

    public record OutgoingActivity(UUID branchId, String branchName, String currency, long count, long completed,
                                   BigDecimal principal, BigDecimal fees, BigDecimal avgCompletionMinutes) {}

    public record PayoutActivity(UUID branchId, String branchName, String currency, long count, BigDecimal amount) {}

    public record ActivityReport(LocalDate from, LocalDate to, List<PurchaseActivity> goldPurchases,
                                 List<OutgoingActivity> outgoingTransfers, List<PayoutActivity> payouts) {}

    // ---- à traiter ----
    public record PendingItem(UUID branchId, String branchName, String queue, String status, long count) {}

    // ---- journalier ----
    public record MovementLine(String entryType, String direction, BigDecimal total, long count) {}

    public record CurrencyDay(String currency, BigDecimal opening, BigDecimal totalIn, BigDecimal totalOut,
                              BigDecimal closing, List<MovementLine> movements) {}

    public record CountLine(String currency, BigDecimal expected, BigDecimal counted, BigDecimal variance,
                            Instant countedAt) {}

    public record DailyReport(UUID branchId, String branchName, LocalDate date, String timezone,
                              List<CurrencyDay> currencies, List<CountLine> counts) {}

    // ---- consolidé ----
    public record CurrencyTotal(String currency, BigDecimal balance) {}

    public record CountryCash(String countryCode, String currency, BigDecimal balance) {}

    public record CountryStock(String countryCode, BigDecimal weightGrams, BigDecimal fineGrams) {}

    public record StockTotal(BigDecimal weightGrams, BigDecimal fineGrams) {}

    public record BranchCash(UUID branchId, String branchName, String currency, BigDecimal balance) {}

    public record ConsolidatedReport(List<CurrencyTotal> cashByCurrency, List<CountryCash> cashByCountry,
                                     StockTotal stockTotal, List<CountryStock> stockByCountry,
                                     List<BranchCash> negativeCash) {}

    // ---- position inter-bureaux ----
    public record PositionRow(UUID originBranchId, String originBranchName, UUID destinationBranchId,
                              String destinationBranchName, String originCurrency, String destinationCurrency,
                              long transferCount, BigDecimal netAtOrigin, BigDecimal destinationAmount,
                              BigDecimal dueToDestination, BigDecimal remainingToPay) {}

    public record CsvFile(String filename, byte[] content) {}
}