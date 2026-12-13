package com.goldsaas.gold_saas;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class TransferFulfilmentFlowTest extends ApiTestSupport {

    private static final String APPROVE = "{\"decision\":\"APPROVED\"}";
    private static final String VERIFY_OK = "{\"idDocumentType\":\"passport\",\"idDocumentNumber\":\"ab 123456\"}";
    private static final String VERIFY_KO = "{\"idDocumentType\":\"PASSPORT\",\"idDocumentNumber\":\"ZZ-000000\"}";
    private static final byte[] PDF = "%PDF-1.4\n%preuve\n".getBytes();
    private static final Pattern CASH_PLANNED = Pattern.compile(
            "\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"kind\"\\s*:\\s*\"CASH\"[^}]*\"status\"\\s*:\\s*\"PLANNED\"");
    private static final Pattern TRANSFER_LINE = Pattern.compile(
            "\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"kind\"\\s*:\\s*\"TRANSFER\"[^}]*\"status\"\\s*:\\s*\"AWAITING_TRANSFER\"");

    private String owner, manager, agent, agentDakar, agentDubai, ownerBeta;
    private String bamako, dakar, dubai;

    @BeforeEach
    void setUp() throws Exception {
        owner = login("alpha-owner@test.com");
        manager = login("alpha-manager@test.com");
        agent = login("alpha-agent-bamako@test.com");
        agentDakar = login("alpha-agent-dakar@test.com");
        agentDubai = login("alpha-agent-dubai@test.com");
        ownerBeta = login("beta-owner@test.com");
        String branches = fetch("/api/v1/branches", owner, 200);
        bamako = branchId(branches, "Bamako");
        dakar = branchId(branches, "Dakar");
        dubai = branchId(branches, "Dubai");

        prepareFx(owner, manager, "XOF", "AED", "0.006");
        prepareTransferPolicy(owner, "3");
        setThreshold(owner, "XOF", "1000000000");          // une seule validation
    }

    @Test
    void cycleCompletAvecChangeEtRemisesPartielles() throws Exception {
        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = beneficiaryWithId(customer);
        String id = find(ID, send("/api/v1/transfers", agent, transferBody(customer, ben, dubai, 500000), 201));
        String incoming = "/api/v1/incoming-transfers/" + id;

        fetch(incoming, agentDubai, 404);                                          // pas validé : invisible du destinataire
        send("/api/v1/transfers/" + id + "/decision", manager, APPROVE, 200);

        // vue du destinataire : le strict nécessaire
        String view = fetch(incoming, agentDubai, 200);
        assertTrue(view.contains("\"destinationAmount\":2910.00"), view);
        assertTrue(view.contains("\"identityVerified\":false"), view);
        assertFalse(view.contains("principalAmount") || view.contains("feeAmount")
                || view.contains("fxRate") || view.contains("AB-123456"), view);
        fetch(incoming, agentDakar, 404);                                          // autre bureau
        fetch(incoming, ownerBeta, 404);                                           // autre entreprise
        fetch(incoming, agent, 404);                                               // bureau d'origine : vue complète sur /transfers
        assertTrue(fetch("/api/v1/incoming-transfers", agentDubai, 200).contains(id));
        assertFalse(fetch("/api/v1/incoming-transfers", agentDakar, 200).contains(id));

        // pas de remise avant réception et contrôle ; 3 tentatives maximum
        send(incoming + "/payouts", agentDubai, payout("1000.00", UUID.randomUUID().toString()), 409);
        assertTrue(send(incoming + "/receive", agentDubai, "", 200).contains("\"status\":\"IN_CONTROL\""));
        send(incoming + "/receive", agentDubai, "", 409);
        send(incoming + "/verify-beneficiary", agentDubai, VERIFY_KO, 422);
        String verified = send(incoming + "/verify-beneficiary", agentDubai, VERIFY_OK, 200);
        assertTrue(verified.contains("\"status\":\"READY_TO_PAY\""), verified);
        assertTrue(verified.contains("\"identityVerified\":true"), verified);

        // preuves : seul le bureau destinataire en dépose
        uploadDocument(agent, "TRANSFER", id, PDF, 404);
        String proof1 = find(ID, uploadDocument(agentDubai, "TRANSFER", id, PDF, 201));
        String proof2 = find(ID, uploadDocument(agentDubai, "TRANSFER", id, PDF, 201));

        // remise partielle : 1 000,00 sur 2 910,00 AED
        String partial = send(incoming + "/payouts", agentDubai, payout("1000.00", proof1), 200);
        assertTrue(partial.contains("\"status\":\"PARTIALLY_PAID\""), partial);
        assertTrue(partial.contains("\"amountPaid\":1000.00"), partial);
        assertTrue(partial.contains("\"remaining\":1910.00"), partial);

        send(incoming + "/payouts", agentDubai, payout("10.00", proof1), 409);                     // une preuve ne sert qu'une fois
        send(incoming + "/payouts", agentDubai, payout("2000.00", proof2), 409);                   // plus que le solde
        send(incoming + "/payouts", agentDubai, payout("1.001", proof2), 400);                     // trop de décimales
        send(incoming + "/payouts", agentDubai, payout("10.00", UUID.randomUUID().toString()), 400); // preuve inconnue

        String done = send(incoming + "/payouts", agentDubai, payout("1910.00", proof2), 200);
        assertTrue(done.contains("\"status\":\"COMPLETED\""), done);
        send(incoming + "/payouts", agentDubai, payout("1.00", proof2), 409);                      // dossier clos

        // vue du bureau d'origine : chronologie complète et accès à la preuve
        String origin = fetch("/api/v1/transfers/" + id, agent, 200);
        assertTrue(origin.contains("\"status\":\"COMPLETED\""), origin);
        assertTrue(origin.contains("\"eventType\":\"BENEFICIARY_VERIFIED\""), origin);
        assertTrue(fetch("/api/v1/documents?ownerType=TRANSFER&ownerId=" + id, agent, 200).contains(proof1));
        fetch("/api/v1/documents/" + proof1 + "/content", agent, 200);
        fetch("/api/v1/documents/" + proof1 + "/content", agentDakar, 404);
    }

    @Test
    void blocageAutomatiqueBlocageManuelEtSeparationDesTaches() throws Exception {
        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = beneficiaryWithId(customer);

        // --- trois pièces non conformes : blocage automatique, levée par la conformité ---
        String id = find(ID, send("/api/v1/transfers", agent, transferBody(customer, ben, dakar, 500000), 201));
        send("/api/v1/transfers/" + id + "/decision", manager, APPROVE, 200);
        String incoming = "/api/v1/incoming-transfers/" + id;
        String verify = incoming + "/verify-beneficiary";
        send(incoming + "/receive", agentDakar, "", 200);
        send(verify, agentDakar, VERIFY_KO, 422);
        send(verify, agentDakar, VERIFY_KO, 422);
        assertTrue(send(verify, agentDakar, VERIFY_KO, 422).contains("bloqu"));
        assertTrue(fetch(incoming, agentDakar, 200).contains("\"status\":\"BLOCKED_COMPLIANCE\""));
        send(verify, agentDakar, VERIFY_OK, 409);                                           // bloqué : plus de contrôle

        String release = "/api/v1/transfers/" + id + "/release";
        send(release, agentDakar, "{\"reason\":\"ok\"}", 403);                              // pas de droit de conformité
        send(release, manager, "{\"reason\":\"\"}", 400);                                   // motif obligatoire
        assertTrue(send(release, manager, "{\"reason\":\"Contrôle effectué\"}", 200).contains("\"status\":\"IN_CONTROL\""));
        assertTrue(send(verify, agentDakar, VERIFY_OK, 200).contains("\"status\":\"READY_TO_PAY\""));

        // --- blocage manuel : aucune remise tant qu'il dure ---
        String proof = find(ID, uploadDocument(agentDakar, "TRANSFER", id, PDF, 201));
        String hold = "/api/v1/transfers/" + id + "/hold";
        send(hold, agentDakar, "{\"reason\":\"test\"}", 403);
        assertTrue(send(hold, manager, "{\"reason\":\"Alerte sanctions\"}", 200).contains("BLOCKED_COMPLIANCE"));
        send(incoming + "/payouts", agentDakar, payout("485000", proof), 409);
        assertTrue(send(release, manager, "{\"reason\":\"Faux positif\"}", 200).contains("\"status\":\"READY_TO_PAY\""));
        assertTrue(send(incoming + "/payouts", agentDakar, payout("485000", proof), 200)
                .contains("\"status\":\"COMPLETED\""));                                    // 500 000 - 3 % = 485 000 XOF

        // --- séparation des tâches : celui qui crée ne remet pas ---
        String id2 = find(ID, send("/api/v1/transfers", owner, transferBody(customer, ben, dakar, 500000), 201));
        send("/api/v1/transfers/" + id2 + "/decision", manager, APPROVE, 200);
        String incoming2 = "/api/v1/incoming-transfers/" + id2;
        send(incoming2 + "/receive", owner, "", 200);
        send(incoming2 + "/verify-beneficiary", owner, VERIFY_OK, 200);
        String proof2 = find(ID, uploadDocument(owner, "TRANSFER", id2, PDF, 201));
        send(incoming2 + "/payouts", owner, payout("485000", proof2), 403);                // le créateur ne remet pas
        assertTrue(send(incoming2 + "/payouts", agentDakar, payout("485000", proof2), 200).contains("COMPLETED"));
    }

    @Test
    void transfertIssuDUnAchatDOrClotureLeDossier() throws Exception {
        prepareMarket(owner, manager);
        AcceptedPurchase a = createAcceptedPurchase(agent, manager, bamako);
        String purchaseUrl = "/api/v1/gold-purchases/" + a.id();
        String ben = beneficiaryWithId(a.customerId());
        String plan = replace(purchaseUrl + "/settlement", agent,
                ("{\"lines\":[{\"kind\":\"CASH\",\"amount\":1000000},{\"kind\":\"TRANSFER\",\"amount\":3821284,"
                        + "\"beneficiaryId\":\"%s\",\"destinationBranchId\":\"%s\"}]}").formatted(ben, dakar), 200);

        // les espèces d'abord : le dossier reste ouvert tant que le transfert n'est pas remis
        String cashLine = find(CASH_PLANNED, plan);
        assertTrue(send(purchaseUrl + "/settlement/lines/" + cashLine + "/pay", agent, "", 200)
                .contains("\"status\":\"SETTLING\""));

        String lineUrl = purchaseUrl + "/settlement/lines/" + find(TRANSFER_LINE, plan) + "/transfer";
        String id = find(ID, send(lineUrl, agent, "", 201));
        send("/api/v1/transfers/" + id + "/decision", manager, APPROVE, 200);

        String incoming = "/api/v1/incoming-transfers/" + id;
        send(incoming + "/receive", agentDakar, "", 200);
        send(incoming + "/verify-beneficiary", agentDakar, VERIFY_OK, 200);
        String proof = find(ID, uploadDocument(agentDakar, "TRANSFER", id, PDF, 201));
        assertTrue(send(incoming + "/payouts", agentDakar, payout("3821284", proof), 200).contains("COMPLETED"));

        String purchase = fetch(purchaseUrl, agent, 200);
        assertTrue(purchase.contains("\"status\":\"COMPLETED\""), purchase);              // dossier clos
        assertTrue(purchase.contains("\"status\":\"TRANSFERRED\""), purchase);            // ligne réglée
    }

    // ---------- helpers ----------

    private String beneficiaryWithId(String customerId) throws Exception {
        return find(ID, send("/api/v1/customers/" + customerId + "/beneficiaries", agent,
                "{\"fullName\":\"Omar Test\",\"countryCode\":\"AE\",\"idDocumentType\":\"PASSPORT\","
                        + "\"idDocumentNumber\":\"AB-123456\"}", 201));
    }

    private String transferBody(String customerId, String beneficiaryId, String destinationId, int amount) {
        return "{\"customerId\":\"%s\",\"beneficiaryId\":\"%s\",\"destinationBranchId\":\"%s\",\"amount\":%d}"
                .formatted(customerId, beneficiaryId, destinationId, amount);
    }

    private String payout(String amount, String proofId) {
        return "{\"amount\":%s,\"proofDocumentId\":\"%s\",\"reference\":\"RECU-%s\"}".formatted(amount, proofId, uniq());
    }
}