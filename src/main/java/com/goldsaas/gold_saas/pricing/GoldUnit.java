// GoldUnit.java
package com.goldsaas.gold_saas.pricing;

import java.math.BigDecimal;

public enum GoldUnit {
    GRAM(BigDecimal.ONE),
    KILOGRAM(new BigDecimal("1000")),
    TROY_OUNCE(new BigDecimal("31.1034768"));

    private final BigDecimal grams;
    GoldUnit(BigDecimal grams) { this.grams = grams; }
    public BigDecimal grams() { return grams; }
}