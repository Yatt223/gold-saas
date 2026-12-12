package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.pricing.CommissionMode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TransferCalculatorTest {

    private static void eq(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "attendu " + expected + " mais " + actual);
    }

    private TransferCalculator.Input in(String principal, String pct, CommissionMode mode, String dest, String fx) {
        return new TransferCalculator.Input(new BigDecimal(principal), "XOF",
                pct == null ? null : new BigDecimal(pct), mode, dest, fx == null ? null : new BigDecimal(fx));
    }

    @Test
    void fraisDeduitsEtChangeEnDirhams() {
        var r = TransferCalculator.compute(in("500000", "3", CommissionMode.DEDUCTED, "AED", "0.006"));
        eq("15000", r.fee());
        eq("485000", r.net());
        eq("500000", r.totalCollected());
        eq("2910.00", r.destinationAmount());      // 485 000 x 0,006
        assertEquals(2, r.destinationAmount().scale());
    }

    @Test
    void fraisPayesSeparement() {
        var r = TransferCalculator.compute(in("500000", "3", CommissionMode.PAID_SEPARATELY, "XOF", null));
        eq("15000", r.fee());
        eq("500000", r.net());
        eq("515000", r.totalCollected());          // le client remet le montant + les frais
        eq("500000", r.destinationAmount());
    }

    @Test
    void arrondiDesFrais() {
        var r = TransferCalculator.compute(in("333", "3", CommissionMode.DEDUCTED, "XOF", null));
        eq("10", r.fee());                          // 9,99 arrondi à 10 (XOF sans décimales)
        eq("323", r.net());
    }

    @Test
    void entreesInvalidesRefusees() {
        assertThrows(IllegalArgumentException.class,                                  // taux de change manquant
                () -> TransferCalculator.compute(in("1000", "0", null, "AED", null)));
        assertThrows(IllegalArgumentException.class,                                  // taux inutile en même devise
                () -> TransferCalculator.compute(in("1000", "0", null, "XOF", "1.5")));
        assertThrows(IllegalArgumentException.class,                                  // converti arrondi à zéro
                () -> TransferCalculator.compute(in("1", "0", null, "EUR", "0.0015")));
        assertThrows(IllegalArgumentException.class,                                  // décimales interdites en XOF
                () -> TransferCalculator.compute(in("1000.5", "0", null, "XOF", null)));
    }


}