package com.goldsaas.gold_saas;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class ReportsFlowTest extends ApiTestSupport {

    private static final String APPROVE = "{\"decision\":\"APPROVED\"}";
    private static final String VERIFY_OK = "{\"idDocumentType\":\"passport\",\"idDocumentNumber\":\"ab 123456\"}";
    private static final byte[] PDF = "%PDF-1.4\n%preuve\n".getBytes();

    private String owner, manager, agent, agentDakar;
    private String bamako, dakar;

    @BeforeEach
    void setUp() throws Exception {
        owner = login("alpha-owner@test.com");
        manager = login("alpha-manager@test.com");
        agent = login("alpha-agent-bamako@test.com");
        agentDakar = login("alpha-agent-dakar@test.com");
        String branches = fetch("/api/v1/branches", owner, 200);
        bamako = branchId(branches, "Bamako");
        dakar = branchId(branches, "Dakar");

        prepareMarket(owner, manager);
        prepareTransferPolicy(owner, "3");
        setThreshold(owner, "XOF", "1000000000");
    }

    @Test
    void lesRapportsRefletentLesOperationsEtLeJournalierEstCoherent() throws Exception {
        String act0 = fetch("/api/v1/reports/activity", owner, 200);
        BigDecimal[] purchases0 = purchaseActivity(act0, bamako);        // [nombre, commission]
        BigDecimal[] outgoing0 = outgoingActivity(act0, bamako);         // [nombre, principal, frais]
        BigDecimal[] payouts0 = payoutActivity(act0, dakar);             // [nombre, montant]
        BigDecimal due0 = dueToDestination(fetch("/api/v1/reports/position", owner, 200), bamako, dakar);

        // un achat d'or accepté et un transfert d'argent remis en totalité
        createAcceptedPurchase(agent, manager, bamako);
        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = createBeneficiaryWithId(agent, customer);
        String transfer = find(ID, send("/api/v1/transfers", agent, cashTransferBody(customer, ben, dakar, 500000), 201));
        send("/api/v1/transfers/" + transfer + "/decision", manager, APPROVE, 200);
        String incoming = "/api/v1/incoming-transfers/" + transfer;
        send(incoming + "/receive", agentDakar, "", 200);
        send(incoming + "/verify-beneficiary", agentDakar, VERIFY_OK, 200);
        String proof = find(ID, uploadDocument(agentDakar, "TRANSFER", transfer, PDF, 201));
        send(incoming + "/payouts", agentDakar,
                "{\"amount\":485000,\"proofDocumentId\":\"%s\",\"reference\":\"RECU-%s\"}".formatted(proof, uniq()), 200);

        String act1 = fetch("/api/v1/reports/activity", owner, 200);
        BigDecimal[] purchases1 = purchaseActivity(act1, bamako);
        BigDecimal[] outgoing1 = outgoingActivity(act1, bamako);
        BigDecimal[] payouts1 = payoutActivity(act1, dakar);

        assertAmount("1", purchases1[0].subtract(purchases0[0]));
        assertAmount("98394", purchases1[1].subtract(purchases0[1]));          // commission de 2 % sur 4 919 678
        assertAmount("1", outgoing1[0].subtract(outgoing0[0]));
        assertAmount("500000", outgoing1[1].subtract(outgoing0[1]));
        assertAmount("15000", outgoing1[2].subtract(outgoing0[2]));            // 3 % de 500 000
        assertAmount("1", payouts1[0].subtract(payouts0[0]));
        assertAmount("485000", payouts1[1].subtract(payouts0[1]));
        assertAmount("485000", dueToDestination(fetch("/api/v1/reports/position", owner, 200), bamako, dakar).subtract(due0));

        // le responsable ne voit que son bureau
        String managerActivity = fetch("/api/v1/reports/activity", manager, 200);
        assertFalse(managerActivity.contains(dakar), managerActivity);

        // rapport journalier : clôture = ouverture + entrées - sorties, et = solde de la caisse
        String daily = fetch("/api/v1/reports/daily?branchId=" + bamako, manager, 200);
        Matcher m = Pattern.compile("\"currency\":\"XOF\",\"opening\":(-?[0-9.]+),\"totalIn\":(-?[0-9.]+),"
                + "\"totalOut\":(-?[0-9.]+),\"closing\":(-?[0-9.]+)").matcher(daily);
        assertTrue(m.find(), daily);
        BigDecimal expectedClosing = new BigDecimal(m.group(1)).add(new BigDecimal(m.group(2))).subtract(new BigDecimal(m.group(3)));
        assertAmount(m.group(4), expectedClosing);
        assertTrue(daily.contains("TRANSFER_COLLECTION"), daily);
        String balances = fetch("/api/v1/cash/balances", manager, 200);
        Matcher b = Pattern.compile("\"branchId\":\"" + bamako + "\"[^}]*\"currency\":\"XOF\"[^}]*\"balance\":(-?[0-9.]+)").matcher(balances);
        assertTrue(b.find());
        assertAmount(m.group(4), new BigDecimal(b.group(1)));

        // jour précis, autre bureau, période invalide
        fetch("/api/v1/reports/daily?branchId=" + bamako + "&date=" + LocalDate.now(ZoneOffset.UTC), manager, 200);
        fetch("/api/v1/reports/daily?branchId=" + dakar, manager, 404);
        fetch("/api/v1/reports/activity?from=2020-01-01&to=2026-12-15", owner, 400);
        fetch("/api/v1/reports/activity?from=2026-12-15&to=2026-12-01", owner, 400);
    }

    @Test
    void lesFilesDAttenteSontCloisonneesParBureau() throws Exception {
        String customer = verifiedCustomer(agent, manager, bamako);
        String ben = createBeneficiaryWithId(agent, customer);
        String transfer = find(ID, send("/api/v1/transfers", agent, cashTransferBody(customer, ben, dakar, 500000), 201));

        assertTrue(Pattern.compile("\"branchId\":\"" + bamako + "\"[^}]*\"queue\":\"OUTGOING_TRANSFER\"[^}]*"
                + "\"status\":\"PENDING_APPROVAL\"").matcher(fetch("/api/v1/reports/pending", owner, 200)).find());

        send("/api/v1/transfers/" + transfer + "/decision", manager, APPROVE, 200);
        assertTrue(Pattern.compile("\"branchId\":\"" + dakar + "\"[^}]*\"queue\":\"INCOMING_TRANSFER\"[^}]*"
                + "\"status\":\"TRANSMITTED\"").matcher(fetch("/api/v1/reports/pending", owner, 200)).find());

        assertFalse(fetch("/api/v1/reports/pending", manager, 200).contains(dakar));    // le responsable de Bamako
        fetch("/api/v1/reports/pending", agent, 403);                                   // l'agent n'a pas les rapports
    }

    @Test
    void lesRapportsDeLEntrepriseSontReservesAuProprietaire() throws Exception {
        send("/api/v1/cash/movements", manager,
                "{\"branchId\":\"%s\",\"currency\":\"XOF\",\"type\":\"FUNDING\",\"amount\":1000,\"reason\":\"test\"}"
                        .formatted(bamako), 201);
        createAcceptedPurchase(agent, manager, bamako);                                  // du stock à Bamako (Mali)

        String consolidated = fetch("/api/v1/reports/consolidated", owner, 200);
        assertTrue(consolidated.contains("\"cashByCurrency\""), consolidated);
        assertTrue(Pattern.compile("\"countryCode\":\"ML\",\"currency\":\"XOF\"").matcher(consolidated).find(), consolidated);
        assertTrue(Pattern.compile("\"stockByCountry\":\\[[^\\]]*\"countryCode\":\"ML\"").matcher(consolidated).find(), consolidated);
        assertTrue(consolidated.contains("\"negativeCash\":["), consolidated);

        fetch("/api/v1/reports/consolidated", manager, 403);
        fetch("/api/v1/reports/position", manager, 403);
        fetch("/api/v1/reports/consolidated", agent, 403);
    }

    @Test
    void lesExportsCsvSontProtegesEtJournalises() throws Exception {
        String activity = fetch("/api/v1/reports/activity/export", manager, 200);
        assertTrue(activity.contains("section,branch,currency,operations"), activity);
        assertFalse(activity.contains(dakar));

        String daily = fetch("/api/v1/reports/daily/export?branchId=" + bamako, manager, 200);
        assertTrue(daily.contains("currency,line,direction,amount,count"), daily);

        assertTrue(fetch("/api/v1/reports/position/export", owner, 200).contains("origin_branch,destination_branch"));
        fetch("/api/v1/reports/position/export", manager, 403);                          // droit de l'entreprise requis
        fetch("/api/v1/reports/activity/export", agent, 403);
        fetch("/api/v1/reports/daily/export?branchId=" + dakar, manager, 404);
    }

    // ---------- lecture des rapports ----------

    private String section(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\":\\[(.*?)\\]", Pattern.DOTALL).matcher(json);
        assertTrue(m.find(), "section absente : " + name);
        return m.group(1);
    }

    private BigDecimal[] purchaseActivity(String json, String branchId) {
        Matcher m = Pattern.compile("\"branchId\":\"" + branchId + "\"[^}]*\"currency\":\"XOF\"[^}]*\"count\":(\\d+)"
                + "[^}]*\"commission\":(-?[0-9.]+)").matcher(section(json, "goldPurchases"));
        return m.find() ? new BigDecimal[]{new BigDecimal(m.group(1)), new BigDecimal(m.group(2))}
                : new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private BigDecimal[] outgoingActivity(String json, String branchId) {
        Matcher m = Pattern.compile("\"branchId\":\"" + branchId + "\"[^}]*\"currency\":\"XOF\"[^}]*\"count\":(\\d+)"
                + "[^}]*\"principal\":(-?[0-9.]+)[^}]*\"fees\":(-?[0-9.]+)").matcher(section(json, "outgoingTransfers"));
        return m.find() ? new BigDecimal[]{new BigDecimal(m.group(1)), new BigDecimal(m.group(2)), new BigDecimal(m.group(3))}
                : new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private BigDecimal[] payoutActivity(String json, String branchId) {
        Matcher m = Pattern.compile("\"branchId\":\"" + branchId + "\"[^}]*\"currency\":\"XOF\"[^}]*\"count\":(\\d+)"
                + "[^}]*\"amount\":(-?[0-9.]+)").matcher(section(json, "payouts"));
        return m.find() ? new BigDecimal[]{new BigDecimal(m.group(1)), new BigDecimal(m.group(2))}
                : new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private BigDecimal dueToDestination(String json, String origin, String destination) {
        Matcher m = Pattern.compile("\"originBranchId\":\"" + origin + "\"[^}]*\"destinationBranchId\":\"" + destination
                + "\"[^}]*\"originCurrency\":\"XOF\"[^}]*\"destinationCurrency\":\"XOF\"[^}]*"
                + "\"dueToDestination\":(-?[0-9.]+)").matcher(json);
        return m.find() ? new BigDecimal(m.group(1)) : BigDecimal.ZERO;
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "attendu " + expected + " mais " + actual);
    }
}