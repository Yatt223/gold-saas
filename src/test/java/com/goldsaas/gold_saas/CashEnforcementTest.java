package com.goldsaas.gold_saas;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@TestPropertySource(properties = "app.cash.enforce-sufficient-balance=true")
class CashEnforcementTest extends ApiTestSupport {

    @Test
    void uneSortieSuperieureAuSoldeEstRefusee() throws Exception {
        String dev = login("developer@test.com");
        String owner = login("alpha-owner@test.com");

        // un bureau neuf en euros : caisse vierge
        Matcher company = Pattern.compile("\"id\":\"([0-9a-fA-F-]{36})\",\"legalName\":\"Alpha Gold SARL\"")
                .matcher(fetch("/api/v1/platform/companies", dev, 200));
        assertTrue(company.find());
        String code = "T" + uniq().replace("-", "").toUpperCase();
        String branch = find(ID, send("/api/v1/platform/companies/" + company.group(1) + "/branches", dev,
                ("{\"code\":\"%s\",\"name\":\"Test caisse\",\"countryCode\":\"FR\","
                        + "\"timezone\":\"Europe/Paris\",\"baseCurrency\":\"EUR\"}").formatted(code), 201));

        String movements = "/api/v1/cash/movements";
        send(movements, owner, body(branch, "FUNDING", "1000"), 201);
        assertTrue(send(movements, owner, body(branch, "WITHDRAWAL", "1500"), 409).contains("Caisse insuffisante"));
        send(movements, owner, body(branch, "WITHDRAWAL", "600"), 201);

        String balances = fetch("/api/v1/cash/balances", owner, 200);
        assertTrue(Pattern.compile("\"branchId\":\"" + branch + "\"[^}]*\"balance\":400.00").matcher(balances).find(),
                balances);
    }

    private String body(String branchId, String type, String amount) {
        return "{\"branchId\":\"%s\",\"currency\":\"EUR\",\"type\":\"%s\",\"amount\":%s,\"reason\":\"test\"}"
                .formatted(branchId, type, amount);
    }
}