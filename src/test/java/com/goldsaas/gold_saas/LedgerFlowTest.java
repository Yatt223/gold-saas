package com.goldsaas.gold_saas;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class LedgerFlowTest extends ApiTestSupport {

    private static final String APPROVE = "{\"decision\":\"APPROVED\"}";
    private static final String VERIFY_OK = "{\"idDocumentType\":\"passport\",\"idDocumentNumber\":\"ab 123456\"}";
    private static final String CASH_ONLY = "{\"lines\":[{\"kind\":\"CASH\",\"amount\":4821284}]}";
    private static final byte[] PDF = "%PDF-1.4\n%preuve\n".getBytes();
    private static final Pattern CASH_PLANNED = Pattern.compile(
            "\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"\\s*,\\s*\"kind\"\\s*:\\s*\"CASH\"[^}]*\"status\"\\s*:\\s*\"PLANNED\"");

    private String owner, manager, agent, agentDakar, ownerBeta;
    private String bamako, dakar;

    @BeforeEach
    void setUp() throws Exception {
        owner = login("alpha-owner@test.com");
        manager = login("alpha-manager@test.com");
        agent = login("alpha-agent-bamako@test.com");
        agentDakar = login("alpha-agent-dakar@test.com");
        ownerBeta = login("beta-owner@test.com");
        String branches = fetch("/api/v1/branches", owner, 200);
        bamako = branchId(branches, "Bamako");
        dakar = branchId(branches, "Dakar");

        prepareMarket(owner, manager);
        prepareTransferPolicy(owner, "3");
        setThreshold(owner, "XOF", "1000000000");
    }

    @Test
    void leTransfertAlimenteLaCaisseEtLesAnnulationsLaCorrigent() throws Exception {
        BigDecimal b0 = cash(owner, bamako, "XOF");
        BigDecimal d0 = cash(owner, dakar, "XOF");
        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = createBeneficiaryWithId(agent, customer);

        // T1 : espèces encaissées à Bamako, puis transfert rejeté -> restituées
        String t1 = find(ID, send("/api/v1/transfers", agent, cashTransferBody(customer, ben, dakar, 500000), 201));
        assertAmount("500000", cash(owner, bamako, "XOF").subtract(b0));
        send(decision(t1), manager, "{\"decision\":\"REJECTED\",\"reason\":\"Pièce illisible\"}", 200);
        assertAmount("0", cash(owner, bamako, "XOF").subtract(b0));
        send(decision(t1), owner, APPROVE, 409);                                   // pas de second remboursement

        // T2 : remis en totalité à Dakar (500 000 - 3 % = 485 000)
        String t2 = find(ID, send("/api/v1/transfers", agent, cashTransferBody(customer, ben, dakar, 500000), 201));
        send(decision(t2), manager, APPROVE, 200);
        String proof2 = prepareDelivery(t2);
        send("/api/v1/incoming-transfers/" + t2 + "/payouts", agentDakar, payoutBody("485000", proof2), 200);
        assertAmount("485000", d0.subtract(cash(owner, dakar, "XOF")));

        // T3 : annulé après transmission, avant toute remise -> restitué
        String t3 = find(ID, send("/api/v1/transfers", agent, cashTransferBody(customer, ben, dakar, 500000), 201));
        send(decision(t3), manager, APPROVE, 200);
        String cancel3 = "/api/v1/transfers/" + t3 + "/cancel";
        assertTrue(send(cancel3, manager, "{\"reason\":\"Client renonce\"}", 200).contains("\"status\":\"CANCELLED\""));
        send(cancel3, manager, "{\"reason\":\"Client renonce\"}", 409);            // déjà annulé

        // T4 : remise partielle effectuée -> l'annulation n'est plus possible
        String t4 = find(ID, send("/api/v1/transfers", agent, cashTransferBody(customer, ben, dakar, 500000), 201));
        send(decision(t4), manager, APPROVE, 200);
        String proof4 = prepareDelivery(t4);
        send("/api/v1/incoming-transfers/" + t4 + "/payouts", agentDakar, payoutBody("100000", proof4), 200);
        send("/api/v1/transfers/" + t4 + "/cancel", manager, "{\"reason\":\"trop tard\"}", 409);

        // bilan : encaissé T2 + T4 à Bamako ; remis 485 000 + 100 000 à Dakar
        assertAmount("1000000", cash(owner, bamako, "XOF").subtract(b0));
        assertAmount("585000", d0.subtract(cash(owner, dakar, "XOF")));
    }

    @Test
    void lAcceptationAlimenteLeStockEtLeReglementSortLesEspeces() throws Exception {
        BigDecimal[] s0 = stock(owner, bamako);
        BigDecimal c0 = cash(owner, bamako, "XOF");

        // dossier accepté : 100 g bruts, 75 g d'or fin entrent en stock
        AcceptedPurchase p1 = createAcceptedPurchase(agent, manager, bamako);
        BigDecimal[] s1 = stock(owner, bamako);
        assertAmount("100", s1[0].subtract(s0[0]));
        assertAmount("75", s1[1].subtract(s0[1]));

        // annulé après acceptation : l'or est restitué au client
        send("/api/v1/gold-purchases/" + p1.id() + "/cancel", manager, "{\"reason\":\"Client renonce\"}", 200);
        BigDecimal[] s2 = stock(owner, bamako);
        assertAmount("0", s2[0].subtract(s0[0]));
        assertAmount("0", s2[1].subtract(s0[1]));

        // dossier réglé en espèces : l'or reste en stock, la caisse sort le net
        AcceptedPurchase p2 = createAcceptedPurchase(agent, manager, bamako);
        String settlement = "/api/v1/gold-purchases/" + p2.id() + "/settlement";
        String plan = replace(settlement, agent, CASH_ONLY, 200);
        String done = send(settlement + "/lines/" + find(CASH_PLANNED, plan) + "/pay", agent, "", 200);
        assertTrue(done.contains("\"status\":\"COMPLETED\""), done);

        assertAmount("-4821284", cash(owner, bamako, "XOF").subtract(c0));
        BigDecimal[] s3 = stock(owner, bamako);
        assertAmount("100", s3[0].subtract(s0[0]));
        assertAmount("75", s3[1].subtract(s0[1]));
    }

    @Test
    void mouvementsManuelsComptageStockEtCloisonnement() throws Exception {
        createAcceptedPurchase(agent, manager, bamako);                              // garantit du stock

        // --- alimentation et retrait de caisse (responsable) ---
        BigDecimal b0 = cash(owner, bamako, "XOF");
        send("/api/v1/cash/movements", agent, movement(bamako, "FUNDING", "100000000"), 403);
        send("/api/v1/cash/movements", manager,
                "{\"branchId\":\"%s\",\"currency\":\"XOF\",\"type\":\"FUNDING\",\"amount\":1000,\"reason\":\"\"}"
                        .formatted(bamako), 400);
        send("/api/v1/cash/movements", manager, movement(bamako, "FUNDING", "100000000"), 201);
        send("/api/v1/cash/movements", manager, movement(bamako, "WITHDRAWAL", "400000"), 201);
        assertAmount("99600000", cash(owner, bamako, "XOF").subtract(b0));

        // --- comptage : un manque de 5 000 est constaté et ajusté ---
        BigDecimal expected = cash(owner, bamako, "XOF");
        String counted = expected.subtract(new BigDecimal("5000")).toPlainString();
        send("/api/v1/cash/counts", agent, count(bamako, counted), 403);
        String res = send("/api/v1/cash/counts", manager, count(bamako, counted), 201);
        assertTrue(res.contains("\"variance\":-5000"), res);
        assertAmount("-5000", cash(owner, bamako, "XOF").subtract(expected));

        String again = send("/api/v1/cash/counts", manager, count(bamako, counted), 201);   // plus d'écart
        assertTrue(again.contains("\"variance\":0"), again);
        assertTrue(again.contains("\"adjustmentEntryId\":null"), again);

        // --- stock : envoi à l'affineur, refus si insuffisant ---
        String dispatch = "/api/v1/gold-stock/dispatches";
        send(dispatch, agent, dispatchBody(bamako, "10", "7.5"), 403);
        send(dispatch, manager, dispatchBody(bamako, "1000000", "750000"), 409);
        send(dispatch, manager, dispatchBody(bamako, "5", "6"), 400);                // plus d'or fin que de poids
        BigDecimal[] before = stock(manager, bamako);
        send(dispatch, manager, dispatchBody(bamako, "10", "7.5"), 201);
        BigDecimal[] after = stock(manager, bamako);
        assertAmount("-10", after[0].subtract(before[0]));
        assertAmount("-7.5", after[1].subtract(before[1]));

        // --- cloisonnement ---
        String managerView = fetch("/api/v1/cash/balances", manager, 200);
        assertFalse(managerView.contains(dakar), managerView);                       // un responsable ne voit que ses bureaux
        fetch("/api/v1/cash/balances", agentDakar, 403);
        assertFalse(fetch("/api/v1/cash/balances", ownerBeta, 200).contains(bamako));
        send("/api/v1/cash/movements", ownerBeta, movement(bamako, "FUNDING", "1000"), 403);
        send(dispatch, ownerBeta, dispatchBody(bamako, "1", "1"), 403);
    }

    // ---------- helpers ----------

    private String decision(String transferId) {
        return "/api/v1/transfers/" + transferId + "/decision";
    }

    /** Réception, contrôle d'identité et dépôt de la preuve : renvoie l'identifiant de la preuve. */
    private String prepareDelivery(String transferId) throws Exception {
        String incoming = "/api/v1/incoming-transfers/" + transferId;
        send(incoming + "/receive", agentDakar, "", 200);
        send(incoming + "/verify-beneficiary", agentDakar, VERIFY_OK, 200);
        return find(ID, uploadDocument(agentDakar, "TRANSFER", transferId, PDF, 201));
    }

    private String payoutBody(String amount, String proofId) {
        return "{\"amount\":%s,\"proofDocumentId\":\"%s\",\"reference\":\"RECU-%s\"}".formatted(amount, proofId, uniq());
    }

    private String movement(String branchId, String type, String amount) {
        return "{\"branchId\":\"%s\",\"currency\":\"XOF\",\"type\":\"%s\",\"amount\":%s,\"reason\":\"Test Mouvement\"}"
                .formatted(branchId, type, amount);
    }

    private String count(String branchId, String counted) {
        return "{\"branchId\":\"%s\",\"currency\":\"XOF\",\"countedAmount\":%s,\"note\":\"Comptage du soir\"}"
                .formatted(branchId, counted);
    }

    private String dispatchBody(String branchId, String weight, String fine) {
        return "{\"branchId\":\"%s\",\"weightGrams\":%s,\"fineGrams\":%s,\"reason\":\"Envoi à l'affineur\"}"
                .formatted(branchId, weight, fine);
    }

    private BigDecimal cash(String token, String branchId, String currency) throws Exception {
        String json = fetch("/api/v1/cash/balances", token, 200);
        Matcher m = Pattern.compile("\"branchId\":\"" + branchId + "\"[^}]*\"currency\":\"" + currency
                + "\"[^}]*\"balance\":(-?[0-9.]+)").matcher(json);
        return m.find() ? new BigDecimal(m.group(1)) : BigDecimal.ZERO;
    }

    /** [poids brut, or fin] en grammes. */
    private BigDecimal[] stock(String token, String branchId) throws Exception {
        String json = fetch("/api/v1/gold-stock/balances", token, 200);
        Matcher m = Pattern.compile("\"branchId\":\"" + branchId + "\"[^}]*\"weightGrams\":(-?[0-9.]+)"
                + "[^}]*\"fineGrams\":(-?[0-9.]+)").matcher(json);
        return m.find() ? new BigDecimal[]{new BigDecimal(m.group(1)), new BigDecimal(m.group(2))}
                : new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "attendu " + expected + " mais " + actual);
    }
}