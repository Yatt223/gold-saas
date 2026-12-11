package com.goldsaas.gold_saas;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class SettlementFlowTest extends ApiTestSupport {

    private static final String CASH_ONLY = "{\"lines\":[{\"kind\":\"CASH\",\"amount\":4821284}]}";   // net du devis : 100 g, 18 carats
    private static final Pattern CASH_PLANNED = Pattern.compile(
            "\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"kind\"\\s*:\\s*\"CASH\"[^}]*\"status\"\\s*:\\s*\"PLANNED\"");

    private record Accepted(String id, String customerId) {}

    @Test
    void reglementEnEspecesPuisCloture() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        String agentDakar = login("alpha-agent-dakar@test.com");
        String ownerBeta = login("beta-owner@test.com");
        prepareMarket(owner, manager);
        String bamako = branchId(fetch("/api/v1/branches", owner, 200), "Bamako");

        Accepted a = acceptedPurchase(agent, manager, bamako);
        String url = "/api/v1/gold-purchases/" + a.id() + "/settlement";

        // somme différente du net, décimales interdites en XOF, transfert sans bénéficiaire
        replace(url, agent, "{\"lines\":[{\"kind\":\"CASH\",\"amount\":4821283}]}", 400);
        replace(url, agent, "{\"lines\":[{\"kind\":\"CASH\",\"amount\":4821283.5},{\"kind\":\"CASH\",\"amount\":0.5}]}", 400);
        replace(url, agent, "{\"lines\":[{\"kind\":\"TRANSFER\",\"amount\":4821284}]}", 400);

        // isolation par bureau et par entreprise
        replace(url, agentDakar, CASH_ONLY, 404);
        replace(url, ownerBeta, CASH_ONLY, 404);

        // plan, puis re-plan avant tout paiement : l'ancien plan est annulé mais conservé
        assertTrue(replace(url, agent, CASH_ONLY, 200).contains("\"status\":\"SETTLING\""));
        String replanned = replace(url, agent, CASH_ONLY, 200);
        assertTrue(replanned.contains("\"status\":\"CANCELLED\""), replanned);
        String lineId = find(CASH_PLANNED, replanned);

        // paiement : un seul, et seulement dans son périmètre
        String payUrl = url + "/lines/" + lineId + "/pay";
        send(payUrl, agentDakar, "", 404);
        send(payUrl, ownerBeta, "", 404);
        String done = send(payUrl, agent, "", 200);
        assertTrue(done.contains("\"status\":\"COMPLETED\""), done);

        // le dossier est clos : plus de double paiement, de re-plan ni d'annulation
        send(payUrl, agent, "", 409);
        replace(url, agent, CASH_ONLY, 409);
        send("/api/v1/gold-purchases/" + a.id() + "/cancel", manager, "{\"reason\":\"test\"}", 409);
    }

    @Test
    void reglementMixteEtAnnulation() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        prepareMarket(owner, manager);
        String branches = fetch("/api/v1/branches", owner, 200);
        String bamako = branchId(branches, "Bamako");
        String dakar = branchId(branches, "Dakar");

        // --- règlement mixte : une partie en espèces, le reste en transfert vers Dakar ---
        Accepted a = acceptedPurchase(agent, manager, bamako);
        String url = "/api/v1/gold-purchases/" + a.id() + "/settlement";
        String benId = beneficiary(agent, a.customerId());
        String mixed = "{\"lines\":[{\"kind\":\"CASH\",\"amount\":1000000},{\"kind\":\"TRANSFER\",\"amount\":3821284,"
                + "\"beneficiaryId\":\"%s\",\"destinationBranchId\":\"%s\"}]}";

        replace(url, agent, mixed.formatted(benId, bamako), 400);                         // destination = bureau d'origine
        String otherBen = beneficiary(agent, createCustomer(agent, bamako));
        replace(url, agent, mixed.formatted(otherBen, dakar), 404);                       // bénéficiaire d'un autre client

        String planned = replace(url, agent, mixed.formatted(benId, dakar), 200);
        assertTrue(planned.contains("\"status\":\"AWAITING_TRANSFER\""), planned);
        String after = send(url + "/lines/" + find(CASH_PLANNED, planned) + "/pay", agent, "", 200);
        assertTrue(after.contains("\"status\":\"SETTLING\""), after);                      // le transfert reste à traiter

        String cancelUrl = "/api/v1/gold-purchases/" + a.id() + "/cancel";
        send(cancelUrl, agent, "{\"reason\":\"test\"}", 403);                              // l'agent n'annule pas
        send(cancelUrl, manager, "{\"reason\":\"test\"}", 409);                            // un paiement a déjà eu lieu

        // --- annulation d'un dossier sans paiement ---
        Accepted b = acceptedPurchase(agent, manager, bamako);
        String urlB = "/api/v1/gold-purchases/" + b.id() + "/settlement";
        String lineB = find(CASH_PLANNED, replace(urlB, agent, CASH_ONLY, 200));
        String cancelB = "/api/v1/gold-purchases/" + b.id() + "/cancel";

        send(cancelB, agent, "{\"reason\":\"Client parti\"}", 403);
        send(cancelB, manager, "{\"reason\":\"\"}", 400);                                  // motif obligatoire
        assertTrue(send(cancelB, manager, "{\"reason\":\"Client parti\"}", 200).contains("\"status\":\"CANCELLED\""));
        send(urlB + "/lines/" + lineB + "/pay", agent, "", 409);                           // plus de paiement possible
    }

    // ---------- helpers ----------

    private Accepted acceptedPurchase(String agent, String manager, String bamako) throws Exception {
        String customerId = createCustomer(agent, bamako);
        send("/api/v1/customers/" + customerId + "/kyc", manager, "{\"status\":\"VERIFIED\"}", 200);
        String json = send("/api/v1/gold-purchases", agent,
                "{\"customerId\":\"%s\",\"quote\":{\"weightGrams\":100,\"carats\":18}}".formatted(customerId), 201);
        String id = find(ID, json);
        send("/api/v1/gold-purchases/" + id + "/decision", agent,
                "{\"decision\":\"ACCEPTED\",\"quoteNo\":1,\"mode\":\"IN_PERSON_SIGNATURE\",\"reference\":\"SIG-%s\"}"
                        .formatted(uniq()), 200);
        return new Accepted(id, customerId);
    }

    private String beneficiary(String agent, String customerId) throws Exception {
        return find(ID, send("/api/v1/customers/" + customerId + "/beneficiaries", agent,
                "{\"fullName\":\"Omar Test\",\"countryCode\":\"AE\"}", 201));
    }
}