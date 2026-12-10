package com.goldsaas.gold_saas.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class GoldValuation {
    private GoldValuation() {}

    /** Règle d'arrondi monétaire : à valider avec le client. */
    public static final RoundingMode MONEY_ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record Input(BigDecimal weightGrams, BigDecimal purity,
                        BigDecimal pricePerUnit, GoldUnit priceUnit, String priceCurrency,
                        String payoutCurrency, BigDecimal fxRate,
                        BigDecimal commissionPercent, CommissionMode commissionMode) {}

    public record Result(BigDecimal fineGoldGrams, BigDecimal pricePerGramPure, String priceCurrency,
                         BigDecimal grossInPriceCurrency, BigDecimal fxRate, String payoutCurrency,
                         BigDecimal grossValue, BigDecimal commissionPercent, CommissionMode commissionMode,
                         BigDecimal commissionAmount, BigDecimal netPayable, BigDecimal feeToPay) {}

    public static Result compute(Input in) {
        require(in.weightGrams().signum() > 0, "Poids invalide");
        require(in.purity().signum() > 0 && in.purity().compareTo(BigDecimal.ONE) <= 0, "Pureté invalide");
        require(in.pricePerUnit().signum() > 0, "Cours invalide");
        require(in.commissionPercent().signum() >= 0 && in.commissionPercent().compareTo(HUNDRED) <= 0,
                "Taux de commission invalide");

        int priceScale = CurrencyRules.scale(in.priceCurrency());
        int payoutScale = CurrencyRules.scale(in.payoutCurrency());
        boolean sameCurrency = in.priceCurrency().equals(in.payoutCurrency());
        if (sameCurrency) {
            require(in.fxRate() == null, "Aucun taux de change attendu pour une même devise");
        } else {
            require(in.fxRate() != null && in.fxRate().signum() > 0,
                    "Taux de change obligatoire entre " + in.priceCurrency() + " et " + in.payoutCurrency());
        }

        BigDecimal fine = in.weightGrams().multiply(in.purity());                      // exact
        BigDecimal perGram = in.pricePerUnit().divide(in.priceUnit().grams(), 12, RoundingMode.HALF_EVEN);
        BigDecimal grossExact = fine.multiply(perGram);

        BigDecimal grossInPriceCurrency = grossExact.setScale(priceScale, MONEY_ROUNDING);
        BigDecimal payoutExact = sameCurrency ? grossExact : grossExact.multiply(in.fxRate());
        BigDecimal gross = payoutExact.setScale(payoutScale, MONEY_ROUNDING);          // un seul arrondi

        // commission sur le brut déjà arrondi : les lignes affichées s'additionnent toujours
        BigDecimal commission = gross.multiply(in.commissionPercent())
                .divide(HUNDRED, payoutScale, MONEY_ROUNDING);

        BigDecimal net;
        BigDecimal feeToPay;
        if (in.commissionMode() == CommissionMode.DEDUCTED) {
            net = gross.subtract(commission);
            feeToPay = BigDecimal.ZERO.setScale(payoutScale);
        } else {
            net = gross;
            feeToPay = commission;
        }
        return new Result(fine, perGram, in.priceCurrency(), grossInPriceCurrency, in.fxRate(),
                in.payoutCurrency(), gross, in.commissionPercent(), in.commissionMode(),
                commission, net, feeToPay);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}