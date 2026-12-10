package com.goldsaas.gold_saas.pricing;

import java.util.Currency;

public final class CurrencyRules {
    private CurrencyRules() {}

    public static String require(String code) {
        try {
            Currency.getInstance(code);
            return code;
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Code devise invalide : " + code);
        }
    }

    /** Nombre de décimales de la devise : 0 pour XOF et XAF, 2 pour EUR, USD, AED. */
    public static int scale(String code) {
        require(code);
        return Math.max(Currency.getInstance(code).getDefaultFractionDigits(), 0);
    }
}