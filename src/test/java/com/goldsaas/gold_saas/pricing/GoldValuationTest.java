package com.goldsaas.gold_saas.pricing;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class GoldValuationTest {

    private static void eq(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "attendu " + expected + " mais " + actual);
    }

    private GoldValuation.Input input(String price, GoldUnit unit, String priceCcy, String payoutCcy,
                                      String fx, String percent, CommissionMode mode) {
        return new GoldValuation.Input(new BigDecimal("100"), new BigDecimal("0.750"),
                new BigDecimal(price), unit, priceCcy, payoutCcy,
                fx == null ? null : new BigDecimal(fx), new BigDecimal(percent), mode);
    }

    @Test
    void exempleDuCahierDesCharges() {
        var r = GoldValuation.compute(input("100", GoldUnit.GRAM, "EUR", "EUR", null, "2", CommissionMode.DEDUCTED));
        eq("75", r.fineGoldGrams());
        eq("7500.00", r.grossValue());
        eq("150.00", r.commissionAmount());
        eq("7350.00", r.netPayable());
        eq("0", r.feeToPay());
    }

    @Test
    void conversionEnXofSansDecimales() {
        var r = GoldValuation.compute(input("100", GoldUnit.GRAM, "EUR", "XOF", "655.957", "2", CommissionMode.DEDUCTED));
        assertEquals(0, r.grossValue().scale());
        eq("4919678", r.grossValue());          // 7500 x 655,957 = 4 919 677,5 -> arrondi vers le haut
        eq("98394", r.commissionAmount());      // 2 % de 4 919 678 = 98 393,56
        eq("4821284", r.netPayable());
        assertEquals(r.grossValue(), r.netPayable().add(r.commissionAmount()));   // les lignes s'additionnent
    }

    @Test
    void commissionPayeeSeparement() {
        var r = GoldValuation.compute(input("100", GoldUnit.GRAM, "EUR", "EUR", null, "2", CommissionMode.PAID_SEPARATELY));
        eq("7500.00", r.netPayable());
        eq("150.00", r.feeToPay());
    }

    @Test
    void coursEnOnceTroy() {
        var r = GoldValuation.compute(input("2000", GoldUnit.TROY_OUNCE, "EUR", "EUR", null, "0", CommissionMode.DEDUCTED));
        eq("4822.61", r.grossValue());          // 75 g x 2000 / 31,1034768
    }

    @Test
    void entreesInvalidesRefusees() {
        var ok = input("100", GoldUnit.GRAM, "EUR", "EUR", null, "2", CommissionMode.DEDUCTED);
        assertThrows(IllegalArgumentException.class, () -> GoldValuation.compute(new GoldValuation.Input(
                BigDecimal.ZERO, ok.purity(), ok.pricePerUnit(), ok.priceUnit(), "EUR", "EUR", null,
                ok.commissionPercent(), ok.commissionMode())));                       // poids nul
        assertThrows(IllegalArgumentException.class, () -> GoldValuation.compute(new GoldValuation.Input(
                ok.weightGrams(), new BigDecimal("1.2"), ok.pricePerUnit(), ok.priceUnit(), "EUR", "EUR", null,
                ok.commissionPercent(), ok.commissionMode())));                       // pureté > 1
        assertThrows(IllegalArgumentException.class, () -> GoldValuation.compute(
                input("100", GoldUnit.GRAM, "EUR", "XOF", null, "2", CommissionMode.DEDUCTED)));  // change manquant
        assertThrows(IllegalArgumentException.class, () -> GoldValuation.compute(
                input("100", GoldUnit.GRAM, "EUR", "EUR", "1.5", "2", CommissionMode.DEDUCTED))); // change inutile
    }
}