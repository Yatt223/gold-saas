package com.goldsaas.gold_saas;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@TestPropertySource(properties = "app.storage.root=target/test-storage")
class CustomerIsolationTest {
    @Autowired MockMvc mvc;

    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final byte[] PDF = "%PDF-1.4\n%test\n".getBytes();

    private String ownerAlpha, agentBamako, agentDakar, manager, ownerBeta;
    private String bamakoId, dakarId;

    @BeforeEach
    void setUp() throws Exception {
        ownerAlpha = login("alpha-owner@test.com");
        agentBamako = login("alpha-agent-bamako@test.com");
        agentDakar = login("alpha-agent-dakar@test.com");
        manager = login("alpha-manager@test.com");
        ownerBeta = login("beta-owner@test.com");
        String branches = mvc.perform(get("/api/v1/branches").header("Authorization", "Bearer " + ownerAlpha))
                .andReturn().getResponse().getContentAsString();
        bamakoId = branchId(branches, "Bamako");
        dakarId = branchId(branches, "Dakar");
    }

    @Test
    void agentCreeUnClientDansSonAgence() throws Exception {
        String json = mvc.perform(post("/api/v1/customers").header("Authorization", "Bearer " + agentBamako)
                        .contentType(JSON).content(customerBody(bamakoId, uniq())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kycStatus").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        assertTrue(json.contains("\"customerNumber\":\"CUS-"), json);
    }

    @Test
    void agentNePeutPasCreerDansUneAutreAgence() throws Exception {
        mvc.perform(post("/api/v1/customers").header("Authorization", "Bearer " + agentBamako)
                        .contentType(JSON).content(customerBody(dakarId, uniq())))
                .andExpect(status().isForbidden());
    }

    @Test
    void isolationEntreAgencesEtEntreEntreprises() throws Exception {
        String id = createCustomer(agentBamako, bamakoId);

        expectCustomer(id, agentBamako, 200);
        expectCustomer(id, ownerAlpha, 200);     // le patron voit tout son tenant
        expectCustomer(id, agentDakar, 404);     // autre agence, même entreprise
        expectCustomer(id, ownerBeta, 404);      // autre entreprise
    }

    @Test
    void identiteDejaEnregistreeRenvoie409() throws Exception {
        String idNumber = uniq();
        mvc.perform(post("/api/v1/customers").header("Authorization", "Bearer " + agentBamako)
                        .contentType(JSON).content(customerBody(bamakoId, idNumber)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/customers").header("Authorization", "Bearer " + agentBamako)
                        .contentType(JSON).content(customerBody(bamakoId, idNumber)))
                .andExpect(status().isConflict());
    }

    @Test
    void separationDesTachesSurLeKyc() throws Exception {
        String id = createCustomer(agentBamako, bamakoId);
        String body = "{\"status\":\"VERIFIED\"}";

        mvc.perform(post("/api/v1/customers/" + id + "/kyc").header("Authorization", "Bearer " + agentBamako)
                        .contentType(JSON).content(body))
                .andExpect(status().isForbidden());                       // pas la permission
        mvc.perform(post("/api/v1/customers/" + id + "/kyc").header("Authorization", "Bearer " + manager)
                        .contentType(JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kycStatus").value("VERIFIED"));
    }

    @Test
    void beneficiairesIsolesParClient() throws Exception {
        String customerId = createCustomer(agentBamako, bamakoId);
        String url = "/api/v1/customers/" + customerId + "/beneficiaries";
        String body = "{\"fullName\":\"Omar Test\",\"countryCode\":\"AE\",\"relationship\":\"frere\"}";

        mvc.perform(post(url).header("Authorization", "Bearer " + agentBamako).contentType(JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(get(url).header("Authorization", "Bearer " + agentBamako))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(url).header("Authorization", "Bearer " + agentDakar)).andExpect(status().isNotFound());
        mvc.perform(get(url).header("Authorization", "Bearer " + ownerBeta)).andExpect(status().isNotFound());
    }

    @Test
    void documentsIsolesEtControles() throws Exception {
        String customerId = createCustomer(agentBamako, bamakoId);

        String json = upload(agentBamako, customerId, "id.pdf", "application/pdf", PDF)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andReturn().getResponse().getContentAsString();
        String docId = find(ID, json);

        byte[] downloaded = mvc.perform(get("/api/v1/documents/" + docId + "/content")
                        .header("Authorization", "Bearer " + ownerAlpha))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(PDF, downloaded);

        mvc.perform(get("/api/v1/documents/" + docId + "/content").header("Authorization", "Bearer " + agentDakar))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/documents/" + docId + "/content").header("Authorization", "Bearer " + ownerBeta))
                .andExpect(status().isNotFound());
        upload(ownerBeta, customerId, "id.pdf", "application/pdf", PDF)
                .andExpect(status().isNotFound());                         // dépôt chez un autre tenant

        // faux PDF : le contenu n'est pas un PDF malgré le Content-Type annoncé
        upload(agentBamako, customerId, "evil.pdf", "application/pdf", "<script>alert(1)</script>".getBytes())
                .andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private String login(String email) throws Exception {
        String json = mvc.perform(post("/api/v1/auth/login").contentType(JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return find(TOKEN, json);
    }

    private String createCustomer(String token, String branchId) throws Exception {
        String json = mvc.perform(post("/api/v1/customers").header("Authorization", "Bearer " + token)
                        .contentType(JSON).content(customerBody(branchId, uniq())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return find(ID, json);
    }

    private void expectCustomer(String customerId, String token, int expected) throws Exception {
        mvc.perform(get("/api/v1/customers/" + customerId).header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected));
    }

    private ResultActions upload(String token, String customerId, String name, String type, byte[] data) throws Exception {
        return mvc.perform(multipart("/api/v1/documents")
                .file(new MockMultipartFile("file", name, type, data))
                .param("ownerType", "CUSTOMER").param("ownerId", customerId).param("documentType", "ID_DOCUMENT")
                .header("Authorization", "Bearer " + token));
    }

    private String customerBody(String branchId, String idNumber) {
        return """
                {"branchId":"%s","firstName":"Awa","lastName":"Traore","dateOfBirth":"1985-04-12",
                 "nationality":"ML","phone":"+22370000000","idDocumentType":"PASSPORT","idDocumentNumber":"%s"}
                """.formatted(branchId, idNumber);
    }

    private String branchId(String json, String name) {
        Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"code\"\\s*:\\s*\"[^\"]*\"\\s*,\\s*\"name\"\\s*:\\s*\""
                + Pattern.quote(name) + "\"").matcher(json);
        assertTrue(m.find(), "agence introuvable : " + name);
        return m.group(1);
    }

    private String find(Pattern p, String json) {
        Matcher m = p.matcher(json);
        assertTrue(m.find(), "motif introuvable dans : " + json);
        return m.group(1);
    }

    private String uniq() { return UUID.randomUUID().toString().substring(0, 12); }
}