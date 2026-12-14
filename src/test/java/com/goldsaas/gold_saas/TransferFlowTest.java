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
class TransferFlowTest extends ApiTestSupport {

    private static final String APPROVE = "{\"decision\":\"APPROVED\"}";
    private static final String CASH_ONLY = "{\"lines\":[{\"kind\":\"CASH\",\"amount\":4821284}]}";
    private static final Pattern TRANSFER_LINE = Pattern.compile(
            "\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"kind\"\\s*:\\s*\"TRANSFER\"[^}]*\"status\"\\s*:\\s*\"AWAITING_TRANSFER\"");

    @Test
    void transfertDArgentAvecChangeEtValidationUnique() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        String agentDakar = login("alpha-agent-dakar@test.com");
        String ownerBeta = login("beta-owner@test.com");
        String branches = fetch("/api/v1/branches", owner, 200);
        String bamako = branchId(branches, "Bamako");
        String dubai = branchId(branches, "Dubai");

        prepareFx(owner, manager, "XOF", "AED", "0.006");
        prepareTransferPolicy(owner, "3");
        setThreshold(owner, "XOF", "1000000000");                       // une seule validation

        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = createBeneficiary(agent, customer);
        String body = transferBody(customer, ben, dubai, 500000, null);

        // création : frais, conversion figée, référence
        String key = "k-" + uniq();
        String json = sendWithKey("/api/v1/transfers", agent, body, key, 201);
        assertTrue(json.contains("\"reference\":\"TRF-"), json);
        assertTrue(json.contains("\"feeAmount\":15000"), json);
        assertTrue(json.contains("\"netAmount\":485000"), json);
        assertTrue(json.contains("\"totalCollected\":500000"), json);
        assertTrue(json.contains("\"destinationCurrency\":\"AED\""), json);
        assertTrue(json.contains("\"destinationAmount\":2910.00"), json);
        assertTrue(json.contains("\"status\":\"PENDING_APPROVAL\""), json);
        assertTrue(json.contains("\"requiredApprovals\":1"), json);
        String id = find(ID, json);

        // même clé d'idempotence : le même transfert
        assertTrue(sendWithKey("/api/v1/transfers", agent, body, key, 201).contains(id));

        // isolation par bureau et par entreprise
        fetch("/api/v1/transfers/" + id, agent, 200);
        fetch("/api/v1/transfers/" + id, owner, 200);
        fetch("/api/v1/transfers/" + id, agentDakar, 404);
        fetch("/api/v1/transfers/" + id, ownerBeta, 404);

        // refus : KYC non vérifié, même bureau, change sans taux (XOF -> XAF)
        String pending = createCustomer(agent, bamako);
        send("/api/v1/transfers", agent, transferBody(pending, createBeneficiary(agent, pending), dubai, 1000, null), 422);
        send("/api/v1/transfers", agent, transferBody(customer, ben, bamako, 1000, null), 400);
        send("/api/v1/transfers", agent, transferBody(customer, ben, dubai, 1000, "XAF"), 422);

        // validation : pas l'agent, pas deux fois, puis plus de changement
        String decision = "/api/v1/transfers/" + id + "/decision";
        send(decision, agent, APPROVE, 403);
        String approved = send(decision, manager, APPROVE, 200);
        assertTrue(approved.contains("\"status\":\"TRANSMITTED\""), approved);
        assertTrue(approved.contains("\"eventType\":\"CREATED\""), approved);
        send(decision, manager, APPROVE, 409);
        // après transmission, un transfert non remis peut être annulé : les espèces encaissées sont restituées
        assertTrue(send("/api/v1/transfers/" + id + "/cancel", manager, "{\"reason\":\"test\"}", 200)
                .contains("\"status\":\"CANCELLED\""));
    }

    @Test
    void doubleValidationSeparationDesTachesEtRejet() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        String branches = fetch("/api/v1/branches", owner, 200);
        String bamako = branchId(branches, "Bamako");
        String dakar = branchId(branches, "Dakar");

        prepareTransferPolicy(owner, "3");
        replace("/api/v1/approval-thresholds/XOF", manager, "{\"dualApprovalFrom\":1000000}", 403);   // seul le propriétaire
        setThreshold(owner, "XOF", "1000000");

        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = createBeneficiary(agent, customer);

        // au-dessus du seuil : deux validations distinctes
        String big = send("/api/v1/transfers", agent, transferBody(customer, ben, dakar, 2000000, null), 201);
        assertTrue(big.contains("\"requiredApprovals\":2"), big);
        String bigDecision = "/api/v1/transfers/" + find(ID, big) + "/decision";
        assertTrue(send(bigDecision, manager, APPROVE, 200).contains("\"status\":\"PENDING_APPROVAL\""));
        send(bigDecision, manager, APPROVE, 409);                                                    // pas deux fois le même
        assertTrue(send(bigDecision, owner, APPROVE, 200).contains("\"status\":\"TRANSMITTED\""));

        // le créateur ne valide pas son propre transfert
        String own = send("/api/v1/transfers", manager, transferBody(customer, ben, dakar, 500000, null), 201);
        String ownDecision = "/api/v1/transfers/" + find(ID, own) + "/decision";
        send(ownDecision, manager, APPROVE, 403);
        assertTrue(send(ownDecision, owner, APPROVE, 200).contains("\"status\":\"TRANSMITTED\""));

        // rejet : motif obligatoire, puis définitif
        String toReject = send("/api/v1/transfers", agent, transferBody(customer, ben, dakar, 500000, null), 201);
        String rejectDecision = "/api/v1/transfers/" + find(ID, toReject) + "/decision";
        send(rejectDecision, manager, "{\"decision\":\"REJECTED\"}", 400);
        assertTrue(send(rejectDecision, manager, "{\"decision\":\"REJECTED\",\"reason\":\"Pièce illisible\"}", 200)
                .contains("\"status\":\"REJECTED\""));
        send(rejectDecision, owner, APPROVE, 409);
    }

    @Test
    void transfertIssuDUnAchatDOrEtAnnulation() throws Exception {
        String owner = login("alpha-owner@test.com");
        String manager = login("alpha-manager@test.com");
        String agent = login("alpha-agent-bamako@test.com");
        String agentDakar = login("alpha-agent-dakar@test.com");
        String branches = fetch("/api/v1/branches", owner, 200);
        String bamako = branchId(branches, "Bamako");
        String dakar = branchId(branches, "Dakar");

        prepareMarket(owner, manager);
        setThreshold(owner, "XOF", "1000000000");

        AcceptedPurchase a = createAcceptedPurchase(agent, manager, bamako);
        String purchaseUrl = "/api/v1/gold-purchases/" + a.id();
        String ben = createBeneficiary(agent, a.customerId());
        String plan = replace(purchaseUrl + "/settlement", agent,
                ("{\"lines\":[{\"kind\":\"CASH\",\"amount\":1000000},{\"kind\":\"TRANSFER\",\"amount\":3821284,"
                        + "\"beneficiaryId\":\"%s\",\"destinationBranchId\":\"%s\"}]}").formatted(ben, dakar), 200);
        String lineUrl = purchaseUrl + "/settlement/lines/" + find(TRANSFER_LINE, plan) + "/transfer";

        send(lineUrl, agentDakar, "", 404);                                       // autre bureau
        String t = send(lineUrl, agent, "", 201);
        assertTrue(t.contains("\"sourceType\":\"GOLD_PURCHASE_LINE\""), t);
        assertTrue(t.contains("\"principalAmount\":3821284"), t);
        assertTrue(t.contains("\"feeAmount\":0"), t);                             // pas de seconde commission
        assertTrue(t.contains("\"status\":\"PENDING_APPROVAL\""), t);
        String transferId = find(ID, t);
        send(lineUrl, agent, "", 409);                                            // un seul transfert actif par ligne

        // tant que le transfert existe : ni re-plan, ni annulation du dossier
        replace(purchaseUrl + "/settlement", agent, CASH_ONLY, 409);
        send(purchaseUrl + "/cancel", manager, "{\"reason\":\"test\"}", 409);
        assertTrue(fetch(purchaseUrl, agent, 200).contains("\"status\":\"TRANSFER_CREATED\""));

        // annulation du transfert : la ligne redevient disponible
        String cancel = "/api/v1/transfers/" + transferId + "/cancel";
        send(cancel, agent, "{\"reason\":\"Erreur de saisie\"}", 403);             // l'agent n'annule pas
        send(cancel, manager, "{\"reason\":\"\"}", 400);
        assertTrue(send(cancel, manager, "{\"reason\":\"Erreur de saisie\"}", 200).contains("\"status\":\"CANCELLED\""));
        assertTrue(fetch(purchaseUrl, agent, 200).contains("\"status\":\"AWAITING_TRANSFER\""));
        send(lineUrl, agent, "", 201);                                            // nouveau transfert possible
    }

    private String transferBody(String customerId, String beneficiaryId, String destinationId, int amount,
                                String destinationCurrency) {
        return "{\"customerId\":\"%s\",\"beneficiaryId\":\"%s\",\"destinationBranchId\":\"%s\",\"amount\":%d%s}"
                .formatted(customerId, beneficiaryId, destinationId, amount,
                        destinationCurrency == null ? "" : ",\"destinationCurrency\":\"" + destinationCurrency + "\"");
    }
}