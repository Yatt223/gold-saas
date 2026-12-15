package com.goldsaas.gold_saas.report;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

public final class CsvWriter {
    private CsvWriter() {}

    /** CSV UTF-8 avec BOM (accents corrects dans Excel). */
    public static byte[] write(List<String> header, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(header.stream().map(CsvWriter::text).collect(Collectors.joining(","))).append("\r\n");
        for (List<Object> row : rows) {
            sb.append(row.stream().map(CsvWriter::cell).collect(Collectors.joining(","))).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String cell(Object v) {
        if (v == null) return "";
        if (v instanceof BigDecimal b) return b.toPlainString();     // un nombre reste un nombre, même négatif
        if (v instanceof Number n) return n.toString();
        return text(v.toString());
    }

    /** Neutralise l'injection de formule (=, +, -, @) et échappe virgules, guillemets et retours à la ligne. */
    static String text(String s) {
        String t = s;
        if (!t.isEmpty() && "=+-@\t\r".indexOf(t.charAt(0)) >= 0) t = "'" + t;
        if (t.contains(",") || t.contains("\"") || t.contains("\n") || t.contains("\r")) {
            t = "\"" + t.replace("\"", "\"\"") + "\"";
        }
        return t;
    }
}