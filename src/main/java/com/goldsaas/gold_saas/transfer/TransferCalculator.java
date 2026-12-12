package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.pricing.CommissionMode;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import com.goldsaas.gold_saas.pricing.GoldValuation;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class TransferCalculator {
    private TransferCalculator() {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record Input(BigDecimal principal, String originCurrency, BigDecimal feePercent, CommissionMode feeMode,
                        String destinationCurrency, BigDecimal fxRate) {}

    public record Result(BigDecimal principal, BigDecimal fee, BigDecimal net, BigDecimal totalCollected,
                         String destinationCurrency, BigDecimal fxRate, BigDecimal destinationAmount) {}

    public static Result compute(Input in) {
        int originScale = CurrencyRules.scale(in.originCurrency());
        int destScale = CurrencyRules.scale(in.destinationCurrency());
        require(in.principal().signum() > 0, "Montant invalide");
        require(in.principal().scale() <= originScale,
                "Montant invalide : " + originScale + " décimale(s) maximum en " + in.originCurrency());

        BigDecimal principal = in.principal().setScale(originScale, RoundingMode.UNNECESSARY);
        BigDecimal pct = in.feePercent() == null ? BigDecimal.ZERO : in.feePercent();
        require(pct.signum() >= 0 && pct.compareTo(HUNDRED) <= 0, "Taux de commission invalide");
        require(pct.signum() == 0 || in.feeMode() != null, "Mode de commission manquant");

        BigDecimal fee = principal.multiply(pct).divide(HUNDRED, originScale, GoldValuation.MONEY_ROUNDING);
        boolean deducted = in.feeMode() == CommissionMode.DEDUCTED;
        BigDecimal net = deducted ? principal.subtract(fee) : principal;
        BigDecimal totalCollected = deducted ? principal : principal.add(fee);
        require(net.signum() > 0, "Les frais dépassent le montant envoyé");

        boolean same = in.originCurrency().equals(in.destinationCurrency());
        BigDecimal destinationAmount;
        if (same) {
            require(in.fxRate() == null, "Aucun taux de change attendu pour une même devise");
            destinationAmount = net;
        } else {
            require(in.fxRate() != null && in.fxRate().signum() > 0,
                    "Taux de change obligatoire entre " + in.originCurrency() + " et " + in.destinationCurrency());
            destinationAmount = net.multiply(in.fxRate()).setScale(destScale, GoldValuation.MONEY_ROUNDING);
            require(destinationAmount.signum() > 0, "Le montant converti est nul : montant trop faible");
        }
        return new Result(principal, fee, net, totalCollected, in.destinationCurrency(), in.fxRate(), destinationAmount);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}