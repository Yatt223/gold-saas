package com.goldsaas.gold_saas;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.mock.web.MockMultipartFile;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Helpers communs. Les annotations @SpringBootTest, @AutoConfigureMockMvc et @ActiveProfiles("dev") restent sur chaque classe de test. */
abstract class ApiTestSupport {
    @Autowired protected MockMvc mvc;

    protected static final MediaType JSON = MediaType.APPLICATION_JSON;
    protected static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    protected static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

    protected String login(String email) throws Exception {
        String json = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return find(TOKEN, json);
    }

    protected String send(String url, String token, String body, int expected) throws Exception {
        return mvc.perform(post(url).header("Authorization", "Bearer " + token).contentType(JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    protected String replace(String url, String token, String body, int expected) throws Exception {
        return mvc.perform(put(url).header("Authorization", "Bearer " + token).contentType(JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    protected String fetch(String url, String token, int expected) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    protected String find(Pattern p, String json) {
        Matcher m = p.matcher(json);
        assertTrue(m.find(), "motif introuvable dans : " + json);
        return m.group(1);
    }

    protected String branchId(String json, String name) {
        Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"code\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"name\"\\s*:\\s*\""
                + Pattern.quote(name) + "\"").matcher(json);
        assertTrue(m.find(), "bureau introuvable : " + name);
        return m.group(1);
    }

    protected String uniq() { return UUID.randomUUID().toString().substring(0, 12); }

    protected String createCustomer(String token, String branchId) throws Exception {
        String body = """
                {"branchId":"%s","firstName":"Awa","lastName":"Traore","dateOfBirth":"1985-04-12",
                 "nationality":"ML","phone":"+22370000000","idDocumentType":"PASSPORT","idDocumentNumber":"%s"}
                """.formatted(branchId, uniq());
        return find(ID, send("/api/v1/customers", token, body, 201));
    }

    /** Cours or EUR 100 le gramme, taux EUR -> XOF 655,957 et commission de 2 % : approuvés par le propriétaire. */
    protected void prepareMarket(String owner, String manager) throws Exception {
        String gold = find(ID, send("/api/v1/market-rates", manager, rate("GOLD_PRICE", "EUR", null, "GRAM", "100"), 201));
        send("/api/v1/market-rates/" + gold + "/review", owner, "{\"decision\":\"APPROVED\"}", 200);
        String fx = find(ID, send("/api/v1/market-rates", manager, rate("FX_RATE", "EUR", "XOF", null, "655.957"), 201));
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

    protected String sendWithKey(String url, String token, String body, String key, int expected) throws Exception {
        return mvc.perform(post(url).header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", key).contentType(JSON).content(body))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    protected void prepareFx(String owner, String manager, String base, String quote, String value) throws Exception {
        String fx = find(ID, send("/api/v1/market-rates", manager, rate("FX_RATE", base, quote, null, value), 201));
        send("/api/v1/market-rates/" + fx + "/review", owner, "{\"decision\":\"APPROVED\"}", 200);
    }

    protected void prepareTransferPolicy(String owner, String percent) throws Exception {
        send("/api/v1/commission-policies", owner,
                "{\"serviceType\":\"MONEY_TRANSFER\",\"ratePercent\":" + percent + ",\"mode\":\"DEDUCTED\"}", 201);
    }

    protected void setThreshold(String owner, String currency, String amount) throws Exception {
        replace("/api/v1/approval-thresholds/" + currency, owner, "{\"dualApprovalFrom\":" + amount + "}", 200);
    }

    protected String verifiedCustomer(String agent, String manager, String branchId) throws Exception {
        String customerId = createCustomer(agent, branchId);
        send("/api/v1/customers/" + customerId + "/kyc", manager, "{\"status\":\"VERIFIED\"}", 200);
        return customerId;
    }

    protected String createBeneficiary(String agent, String customerId) throws Exception {
        return find(ID, send("/api/v1/customers/" + customerId + "/beneficiaries", agent,
                "{\"fullName\":\"Omar Test\",\"countryCode\":\"AE\"}", 201));
    }

    protected record AcceptedPurchase(String id, String customerId) {}

    /** Dossier d'achat (100 g, 18 carats : net 4 821 284 XOF) dont le devis est accepté. */
    protected AcceptedPurchase createAcceptedPurchase(String agent, String manager, String branchId) throws Exception {
        String customerId = verifiedCustomer(agent, manager, branchId);
        String id = find(ID, send("/api/v1/gold-purchases", agent,
                "{\"customerId\":\"%s\",\"quote\":{\"weightGrams\":100,\"carats\":18}}".formatted(customerId), 201));
        send("/api/v1/gold-purchases/" + id + "/decision", agent,
                "{\"decision\":\"ACCEPTED\",\"quoteNo\":1,\"mode\":\"IN_PERSON_SIGNATURE\",\"reference\":\"SIG-%s\"}"
                        .formatted(uniq()), 200);
        return new AcceptedPurchase(id, customerId);
    }

    protected String uploadDocument(String token, String ownerType, String ownerId, byte[] data, int expected) throws Exception {
        return mvc.perform(multipart("/api/v1/documents")
                        .file(new MockMultipartFile("file", "preuve.pdf", "application/pdf", data))
                        .param("ownerType", ownerType).param("ownerId", ownerId).param("documentType", "OTHER")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
    }

    protected String createBeneficiaryWithId(String agent, String customerId) throws Exception {
        return find(ID, send("/api/v1/customers/" + customerId + "/beneficiaries", agent,
                "{\"fullName\":\"Omar Test\",\"countryCode\":\"AE\",\"idDocumentType\":\"PASSPORT\","
                        + "\"idDocumentNumber\":\"AB-123456\"}", 201));
    }

    protected String cashTransferBody(String customerId, String beneficiaryId, String destinationId, int amount) {
        return "{\"customerId\":\"%s\",\"beneficiaryId\":\"%s\",\"destinationBranchId\":\"%s\",\"amount\":%d}"
                .formatted(customerId, beneficiaryId, destinationId, amount);
    }
}