package com.goldsaas.gold_saas;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class PricingFlowTest {
    @Autowired MockMvc mvc;

    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

    @Test
    void parcoursCoursApprobationCommissionEtSimulation() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        String agentDakar = login("alpha-agent-dakar@test.com");
        String bamako = branchId(fetch("/api/v1/branches", owner, 200), "Bamako");

        // un agent ne saisit pas de cours ; sans cours approuvé, aucun calcul possible
        send("/api/v1/market-rates", agent, goldBody(), 403);

        // cours de l'or : 100 EUR le gramme d'or pur, saisi par le responsable
        String gold = find(ID, send("/api/v1/market-rates", manager, goldBody(), 201));
        send("/api/v1/market-rates/" + gold + "/review", manager, "{\"decision\":\"APPROVED\"}", 403);   // pas le droit
        send("/api/v1/market-rates/" + gold + "/review", owner, "{\"decision\":\"APPROVED\"}", 200);
        send("/api/v1/market-rates/" + gold + "/review", owner, "{\"decision\":\"APPROVED\"}", 409);     // déjà traité

        // le propriétaire n'approuve pas sa propre saisie
        String own = find(ID, send("/api/v1/market-rates", owner, goldBody(), 201));
        send("/api/v1/market-rates/" + own + "/review", owner, "{\"decision\":\"APPROVED\"}", 403);

        // taux EUR -> XOF
        String fx = find(ID, send("/api/v1/market-rates", manager, fxBody("EUR", "XOF", "655.957"), 201));
        send("/api/v1/market-rates/" + fx + "/review", owner, "{\"decision\":\"APPROVED\"}", 200);

        // commission : seul le propriétaire fixe celle de l'entreprise
        String policy = "{\"serviceType\":\"GOLD_PURCHASE\",\"ratePercent\":2,\"mode\":\"DEDUCTED\"}";
        send("/api/v1/commission-policies", manager, policy, 403);
        send("/api/v1/commission-policies", owner, policy, 201);

        // simulation : 100 g à 18 carats, réglés en XOF (devise du bureau de Bamako)
        String sim = "{\"branchId\":\"%s\",\"weightGrams\":100,\"carats\":18}".formatted(bamako);
        mvc.perform(post("/api/v1/pricing/gold-purchase/simulation").header("Authorization", "Bearer " + agent)
                        .contentType(JSON).content(sim))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valuation.grossValue").value(4919678))
                .andExpect(jsonPath("$.valuation.commissionAmount").value(98394))
                .andExpect(jsonPath("$.valuation.netPayable").value(4821284))
                .andExpect(jsonPath("$.valuation.payoutCurrency").value("XOF"));

        // XAF n'est jamais déduit de XOF : sans taux explicite, refus
        send("/api/v1/pricing/gold-purchase/simulation", agent,
                "{\"branchId\":\"%s\",\"weightGrams\":100,\"carats\":18,\"payoutCurrency\":\"XAF\"}".formatted(bamako), 422);

        // l'agent de Dakar ne simule pas pour le bureau de Bamako
        send("/api/v1/pricing/gold-purchase/simulation", agentDakar, sim, 403);

        // données invalides
        send("/api/v1/pricing/gold-purchase/simulation", agent,
                "{\"branchId\":\"%s\",\"weightGrams\":100}".formatted(bamako), 400);                    // ni carats ni titre
        send("/api/v1/pricing/gold-purchase/simulation", agent,
                "{\"branchId\":\"%s\",\"weightGrams\":100,\"carats\":18,\"fineness\":750}".formatted(bamako), 400); // les deux
    }

    @Test
    void lesCoursEtPoliciesDUneEntrepriseNeFuitentPasChezUneAutre() throws Exception {
        String ownerBeta = login("beta-owner@test.com");
        String dubai = branchId(fetch("/api/v1/branches", ownerBeta, 200), "Dubai");

        mvc.perform(get("/api/v1/market-rates").param("kind", "GOLD_PRICE")
                        .header("Authorization", "Bearer " + ownerBeta))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        send("/api/v1/pricing/gold-purchase/simulation", ownerBeta,
                "{\"branchId\":\"%s\",\"weightGrams\":100,\"carats\":18}".formatted(dubai), 422);
    }

    // ---------- helpers ----------

    private String goldBody() {
        return ("{\"kind\":\"GOLD_PRICE\",\"currency\":\"EUR\",\"unit\":\"GRAM\",\"value\":100,"
                + "\"source\":\"saisie test\",\"publishedAt\":\"%s\",\"validUntil\":\"%s\"}")
                .formatted(Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
    }

    private String fxBody(String base, String quote, String rate) {
        return ("{\"kind\":\"FX_RATE\",\"currency\":\"%s\",\"quoteCurrency\":\"%s\",\"value\":%s,"
                + "\"source\":\"parité test\",\"publishedAt\":\"%s\",\"validUntil\":\"%s\"}")
                .formatted(base, quote, rate, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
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
}