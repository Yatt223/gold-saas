package com.goldsaas.gold_saas.report;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvWriterTest {

    private static String csv(Object... cells) {
        List<List<Object>> rows = List.of(Arrays.asList(cells));
        return new String(CsvWriter.write(List.of("h"), rows), StandardCharsets.UTF_8);
    }

    @Test
    void lesFormulesSontNeutralisees() {
        assertTrue(csv("=1+1").contains("'=1+1"));
        assertTrue(csv("@SUM(A1)").contains("'@SUM(A1)"));
        assertTrue(csv("-texte").contains("'-texte"));
    }

    @Test
    void lesNombresNegatifsRestentDesNombres() {
        String out = csv(new BigDecimal("-5000"), -3L);
        assertTrue(out.contains("-5000,-3"), out);
    }

    @Test
    void virgulesEtGuillemetsSontEchappes() {
        assertTrue(csv("Dakar, \"Nord\"").contains("\"Dakar, \"\"Nord\"\"\""));
    }
}