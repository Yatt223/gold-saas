package com.goldsaas.gold_saas;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class PurchaseFlowTest {
    @Autowired MockMvc mvc;

    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

    @Test
    void parcoursDevisRefusNouveauDevisEtAccord() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        String agentDakar = login("alpha-agent-dakar@test.com");
        String ownerBeta = login("beta-owner@test.com");

        prepareMarket(owner, manager);
        String bamako = branchId(fetch("/api/v1/branches", owner, 200), "Bamako");
        String customerId = createCustomer(agent, bamako);

        // 1. ouverture du dossier : premier devis figé
        String key = "key-" + uniq();
        String json = mvc.perform(post("/api/v1/gold-purchases").header("Authorization", "Bearer " + agent)
                        .header("Idempotency-Key", key).contentType(JSON).content(purchaseBody(customerId, 100)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUOTE_PRESENTED"))
                .andExpect(jsonPath("$.currentQuoteNo").value(1))
                .andExpect(jsonPath("$.quotes[0].status").value("PRESENTED"))
                .andExpect(jsonPath("$.quotes[0].grossValue").value(4919678))
                .andExpect(jsonPath("$.quotes[0].commissionAmount").value(98394))
                .andExpect(jsonPath("$.quotes[0].netPayable").value(4821284))
                .andReturn().getResponse().getContentAsString();
        assertTrue(json.contains("\"reference\":\"GLD-"), json);
        String id = find(ID, json);

        // 2. même clé d'idempotence : le même dossier, pas un doublon
        String again = mvc.perform(post("/api/v1/gold-purchases").header("Authorization", "Bearer " + agent)
                        .header("Idempotency-Key", key).contentType(JSON).content(purchaseBody(customerId, 100)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertEquals(id, find(ID, again));

        // 3. isolation par bureau et par entreprise
        fetch("/api/v1/gold-purchases/" + id, agent, 200);
        fetch("/api/v1/gold-purchases/" + id, owner, 200);
        fetch("/api/v1/gold-purchases/" + id, agentDakar, 404);
        fetch("/api/v1/gold-purchases/" + id, ownerBeta, 404);
        send("/api/v1/gold-purchases", agentDakar, purchaseBody(customerId, 100), 404);   // client d'un autre bureau

        // 4. KYC non vérifié : pas d'acceptation
        String accept1 = decision("ACCEPTED", 1, "IN_PERSON_SIGNATURE", "SIG-001");
        send("/api/v1/gold-purchases/" + id + "/decision", agent, accept1, 422);

        // 5. le responsable vérifie le KYC (pas le créateur de la fiche)
        send("/api/v1/customers/" + customerId + "/kyc", manager, "{\"status\":\"VERIFIED\"}", 200);

        // 6. mauvais numéro de devis, puis refus du devis 1
        send("/api/v1/gold-purchases/" + id + "/decision", agent, decision("ACCEPTED", 2, "OTP", null), 409);
        mvc.perform(post("/api/v1/gold-purchases/" + id + "/decision").header("Authorization", "Bearer " + agent)
                        .contentType(JSON).content(decision("REFUSED", 1, null, null)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUSED"));

        // 7. nouveau devis (120 g) : version 2
        mvc.perform(post("/api/v1/gold-purchases/" + id + "/quotes").header("Authorization", "Bearer " + agent)
                        .contentType(JSON).content(quoteBody(120)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUOTE_PRESENTED"))
                .andExpect(jsonPath("$.currentQuoteNo").value(2))
                .andExpect(jsonPath("$.quotes[1].netPayable").value(5785541))
                .andExpect(jsonPath("$.quotes[0].status").value("REFUSED"));

        // 8. acceptation : mode obligatoire, puis acceptation du devis 2
        send("/api/v1/gold-purchases/" + id + "/decision", agent, decision("ACCEPTED", 2, null, null), 400);
        mvc.perform(post("/api/v1/gold-purchases/" + id + "/decision").header("Authorization", "Bearer " + agent)
                        .contentType(JSON).content(decision("ACCEPTED", 2, "IN_PERSON_SIGNATURE", "SIG-002")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.quotes[1].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.quotes[1].acceptanceReference").value("SIG-002"));

        // 9. l'accord est définitif : pas de nouvelle décision ni de nouveau devis
        send("/api/v1/gold-purchases/" + id + "/decision", agent, decision("ACCEPTED", 2, "OTP", null), 409);
        send("/api/v1/gold-purchases/" + id + "/quotes", agent, quoteBody(130), 409);

        // 10. la liste est limitée au périmètre
        assertTrue(fetch("/api/v1/gold-purchases", agent, 200).contains(id));
        assertFalse(fetch("/api/v1/gold-purchases", agentDakar, 200).contains(id));
    }

    // ---------- helpers ----------

    /** Cours or EUR 100 le gramme, taux EUR -> XOF 655,957 et commission de 2 % : approuvés par le propriétaire. */
    private void prepareMarket(String owner, String manager) throws Exception {
        String gold = find(ID, send("/api/v1/market-rates", manager,
                rate("GOLD_PRICE", "EUR", null, "GRAM", "100"), 201));
        send("/api/v1/market-rates/" + gold + "/review", owner, "{\"decision\":\"APPROVED\"}", 200);
        String fx = find(ID, send("/api/v1/market-rates", manager,
                rate("FX_RATE", "EUR", "XOF", null, "655.957"), 201));
        send("/api/v1/market-rates/" + fx + "/review", owner, "{\"decision\":\"APPROVED\"}", 200);
        send("/api/v1/commission-policies", owner,
                "{\"serviceType\":\"GOLD_PURCHASE\",\"ratePercent\":2,\"mode\":\"DEDUCTED\"}", 201);
    }

    private String rate(String kind, String currency, String quote, String unit, String value) {
        return "{\"kind\":\"%s\",\"currency\":\"%s\"%s%s,\"value\":%s,\"source\":\"test\",\"publishedAt\":\"%s\",\"validUntil\":\"%s\"}"
                .formatted(kind, currency,
                        quote == null ? "" : ",\"quoteCurrency\":\"" + quote + "\"",
                        unit == null ? "" : ",\"unit\":\"" + unit + "\"",
                        value, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
    }

    private String purchaseBody(String customerId, int grams) {
        return "{\"customerId\":\"%s\",\"quote\":%s}".formatted(customerId, quoteBody(grams));
    }

    private String quoteBody(int grams) {
        return "{\"weightGrams\":%d,\"carats\":18,\"testMethod\":\"acide\"}".formatted(grams);
    }

    private String decision(String decision, int quoteNo, String mode, String reference) {
        return "{\"decision\":\"%s\",\"quoteNo\":%d%s%s}".formatted(decision, quoteNo,
                mode == null ? "" : ",\"mode\":\"" + mode + "\"",
                reference == null ? "" : ",\"reference\":\"" + reference + "\"");
    }

    private String createCustomer(String token, String branchId) throws Exception {
        String body = """
                {"branchId":"%s","firstName":"Awa","lastName":"Traore","dateOfBirth":"1985-04-12",
                 "nationality":"ML","phone":"+22370000000","idDocumentType":"PASSPORT","idDocumentNumber":"%s"}
                """.formatted(branchId, uniq());
        return find(ID, send("/api/v1/customers", token, body, 201));
    }

    private String login(String email) throws Exception {
        String json = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return find(TOKEN, json);
    }

    private String send(String url, String token, String body, int expected) throws Exception {
        return mvc.perform(post(url).header("Authorization", "Bearer " + token).contentType(JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private String fetch(String url, String token, int expected) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    private String branchId(String json, String name) {
        Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"code\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"name\"\\s*:\\s*\""
                + Pattern.quote(name) + "\"").matcher(json);
        assertTrue(m.find(), "bureau introuvable : " + name);
        return m.group(1);
    }

    private String find(Pattern p, String json) {
        Matcher m = p.matcher(json);
        assertTrue(m.find(), "motif introuvable dans : " + json);
        return m.group(1);
    }

    private String uniq() { return UUID.randomUUID().toString().substring(0, 12); }
}