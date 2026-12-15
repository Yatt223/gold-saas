package com.goldsaas.gold_saas.report;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.report.ReportDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReportService {
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final JdbcClient jdbc;
    private final AccessService access;
    private final BranchRepository branches;
    private final AuditService audit;

    private record Scope(UUID companyId, Set<UUID> branchIds) {}
    private record Period(LocalDate from, LocalDate to, Instant start, Instant end) {}

    // ======================= rapports =======================

    @Transactional(readOnly = true)
    public ActivityReport activity(AuthUser me, LocalDate from, LocalDate to) {
        Scope s = scope(me);
        Period p = period(from, to);
        if (s.branchIds().isEmpty()) return new ActivityReport(p.from(), p.to(), List.of(), List.of(), List.of());

        List<PurchaseActivity> purchases = jdbc.sql("""
                SELECT b.id AS branch_id, b.name AS branch_name, q.payout_currency AS currency, COUNT(*) AS n,
                       SUM(q.gross_value) AS gross, SUM(q.commission_amount) AS commission, SUM(q.net_payable) AS net
                FROM gold_quotes q
                JOIN gold_purchases gp ON gp.id = q.purchase_id AND gp.company_id = q.company_id
                JOIN branches b ON b.id = gp.branch_id AND b.company_id = gp.company_id
                WHERE q.company_id = :c AND gp.branch_id IN (:ids)
                  AND q.status = 'ACCEPTED' AND gp.status <> 'CANCELLED'
                  AND q.decided_at >= :start AND q.decided_at < :end
                GROUP BY b.id, b.name, q.payout_currency
                ORDER BY b.name, q.payout_currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .param("start", ts(p.start())).param("end", ts(p.end()))
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    return new PurchaseActivity(rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), ccy,
                            rs.getLong("n"), ReportDtos.money(rs.getBigDecimal("gross"), ccy),
                            ReportDtos.money(rs.getBigDecimal("commission"), ccy),
                            ReportDtos.money(rs.getBigDecimal("net"), ccy));
                }).list();

        List<OutgoingActivity> outgoing = jdbc.sql("""
                SELECT b.id AS branch_id, b.name AS branch_name, t.origin_currency AS currency, COUNT(*) AS n,
                       COUNT(*) FILTER (WHERE t.status = 'COMPLETED') AS completed,
                       SUM(t.principal_amount) AS principal, SUM(t.fee_amount) AS fees,
                       AVG(EXTRACT(EPOCH FROM (t.completed_at - t.created_at)) / 60)
                           FILTER (WHERE t.status = 'COMPLETED') AS avg_minutes
                FROM transfers t
                JOIN branches b ON b.id = t.origin_branch_id AND b.company_id = t.company_id
                WHERE t.company_id = :c AND t.origin_branch_id IN (:ids)
                  AND t.created_at >= :start AND t.created_at < :end
                  AND t.status NOT IN ('REJECTED', 'CANCELLED')
                GROUP BY b.id, b.name, t.origin_currency
                ORDER BY b.name, t.origin_currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .param("start", ts(p.start())).param("end", ts(p.end()))
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    BigDecimal avg = rs.getBigDecimal("avg_minutes");
                    return new OutgoingActivity(rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), ccy,
                            rs.getLong("n"), rs.getLong("completed"),
                            ReportDtos.money(rs.getBigDecimal("principal"), ccy),
                            ReportDtos.money(rs.getBigDecimal("fees"), ccy),
                            avg == null ? null : avg.setScale(1, RoundingMode.HALF_UP));
                }).list();

        List<PayoutActivity> payouts = jdbc.sql("""
                SELECT b.id AS branch_id, b.name AS branch_name, tp.currency AS currency, COUNT(*) AS n,
                       SUM(tp.amount) AS amount
                FROM transfer_payouts tp
                JOIN transfers t ON t.id = tp.transfer_id AND t.company_id = tp.company_id
                JOIN branches b ON b.id = t.destination_branch_id AND b.company_id = t.company_id
                WHERE tp.company_id = :c AND t.destination_branch_id IN (:ids)
                  AND tp.paid_at >= :start AND tp.paid_at < :end
                GROUP BY b.id, b.name, tp.currency
                ORDER BY b.name, tp.currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .param("start", ts(p.start())).param("end", ts(p.end()))
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    return new PayoutActivity(rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), ccy,
                            rs.getLong("n"), ReportDtos.money(rs.getBigDecimal("amount"), ccy));
                }).list();

        return new ActivityReport(p.from(), p.to(), purchases, outgoing, payouts);
    }

    @Transactional(readOnly = true)
    public List<PendingItem> pending(AuthUser me) {
        Scope s = scope(me);
        if (s.branchIds().isEmpty()) return List.of();
        Map<UUID, String> names = names(s.companyId());

        record Row(UUID branchId, String queue, String status, long count) {}
        List<Row> rows = jdbc.sql("""
                SELECT t.origin_branch_id AS branch_id, 'OUTGOING_TRANSFER' AS queue, t.status AS status, COUNT(*) AS n
                FROM transfers t
                WHERE t.company_id = :c AND t.origin_branch_id IN (:ids)
                  AND t.status IN ('PENDING_APPROVAL', 'BLOCKED_COMPLIANCE')
                GROUP BY t.origin_branch_id, t.status
                UNION ALL
                SELECT t.destination_branch_id, 'INCOMING_TRANSFER', t.status, COUNT(*)
                FROM transfers t
                WHERE t.company_id = :c AND t.destination_branch_id IN (:ids)
                  AND t.status IN ('TRANSMITTED', 'IN_CONTROL', 'READY_TO_PAY', 'PARTIALLY_PAID', 'BLOCKED_COMPLIANCE')
                GROUP BY t.destination_branch_id, t.status
                UNION ALL
                SELECT gp.branch_id, 'GOLD_PURCHASE', gp.status, COUNT(*)
                FROM gold_purchases gp
                WHERE gp.company_id = :c AND gp.branch_id IN (:ids)
                  AND gp.status IN ('QUOTE_PRESENTED', 'REFUSED', 'ACCEPTED', 'SETTLING')
                GROUP BY gp.branch_id, gp.status
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .query((rs, i) -> new Row(rs.getObject("branch_id", UUID.class), rs.getString("queue"),
                        rs.getString("status"), rs.getLong("n")))
                .list();

        return rows.stream()
                .map(r -> new PendingItem(r.branchId(), names.get(r.branchId()), r.queue(), r.status(), r.count()))
                .sorted(Comparator.comparing(PendingItem::branchName).thenComparing(PendingItem::queue)
                        .thenComparing(PendingItem::status))
                .toList();
    }

    /** Rapport du jour d'un bureau : le jour est celui du fuseau horaire du bureau. */
    @Transactional(readOnly = true)
    public DailyReport daily(AuthUser me, UUID branchId, LocalDate date) {
        UUID companyId = access.requireCompany(me);
        if (!access.accessibleBranchIds(me).contains(branchId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Branch branch = branches.findByIdAndCompanyId(branchId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        ZoneId zone = ZoneId.of(branch.getTimezone());
        LocalDate day = date != null ? date : LocalDate.now(zone);
        Instant start = day.atStartOfDay(zone).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(zone).toInstant();

        Map<String, BigDecimal> opening = new TreeMap<>();
        jdbc.sql("""
                SELECT currency, SUM(CASE WHEN direction = 'IN' THEN amount ELSE -amount END) AS bal
                FROM cash_entries
                WHERE company_id = :c AND branch_id = :b AND created_at < :start
                GROUP BY currency
                """)
                .param("c", companyId).param("b", branchId).param("start", ts(start))
                .query((rs, i) -> {
                    opening.put(rs.getString("currency"), rs.getBigDecimal("bal"));
                    return 0;
                }).list();

        record Mv(String currency, String entryType, String direction, BigDecimal total, long count) {}
        List<Mv> movements = jdbc.sql("""
                SELECT currency, entry_type, direction, SUM(amount) AS total, COUNT(*) AS n
                FROM cash_entries
                WHERE company_id = :c AND branch_id = :b AND created_at >= :start AND created_at < :end
                GROUP BY currency, entry_type, direction
                ORDER BY currency, direction, entry_type
                """)
                .param("c", companyId).param("b", branchId).param("start", ts(start)).param("end", ts(end))
                .query((rs, i) -> new Mv(rs.getString("currency"), rs.getString("entry_type"),
                        rs.getString("direction"), rs.getBigDecimal("total"), rs.getLong("n")))
                .list();

        Set<String> currencies = new TreeSet<>(opening.keySet());
        movements.forEach(m -> currencies.add(m.currency()));

        List<CurrencyDay> days = new ArrayList<>();
        for (String ccy : currencies) {
            List<Mv> mine = movements.stream().filter(m -> m.currency().equals(ccy)).toList();
            BigDecimal in = mine.stream().filter(m -> m.direction().equals("IN")).map(Mv::total).reduce(ZERO, BigDecimal::add);
            BigDecimal out = mine.stream().filter(m -> m.direction().equals("OUT")).map(Mv::total).reduce(ZERO, BigDecimal::add);
            BigDecimal open = opening.getOrDefault(ccy, ZERO);
            days.add(new CurrencyDay(ccy, ReportDtos.money(open, ccy), ReportDtos.money(in, ccy),
                    ReportDtos.money(out, ccy), ReportDtos.money(open.add(in).subtract(out), ccy),
                    mine.stream().map(m -> new MovementLine(m.entryType(), m.direction(),
                            ReportDtos.money(m.total(), ccy), m.count())).toList()));
        }

        List<CountLine> counts = jdbc.sql("""
                SELECT currency, expected_amount, counted_amount, variance, created_at
                FROM cash_counts
                WHERE company_id = :c AND branch_id = :b AND created_at >= :start AND created_at < :end
                ORDER BY created_at
                """)
                .param("c", companyId).param("b", branchId).param("start", ts(start)).param("end", ts(end))
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    return new CountLine(ccy, ReportDtos.money(rs.getBigDecimal("expected_amount"), ccy),
                            ReportDtos.money(rs.getBigDecimal("counted_amount"), ccy),
                            ReportDtos.money(rs.getBigDecimal("variance"), ccy),
                            rs.getObject("created_at", OffsetDateTime.class).toInstant());
                }).list();

        return new DailyReport(branchId, branch.getName(), day, branch.getTimezone(), days, counts);
    }

    @Transactional(readOnly = true)
    public ConsolidatedReport consolidated(AuthUser me) {
        Scope s = scope(me);
        if (s.branchIds().isEmpty()) {
            return new ConsolidatedReport(List.of(), List.of(), new StockTotal(ZERO, ZERO), List.of(), List.of());
        }
        List<CurrencyTotal> byCurrency = jdbc.sql("""
                SELECT currency, SUM(CASE WHEN direction = 'IN' THEN amount ELSE -amount END) AS bal
                FROM cash_entries WHERE company_id = :c AND branch_id IN (:ids)
                GROUP BY currency ORDER BY currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    return new CurrencyTotal(ccy, ReportDtos.money(rs.getBigDecimal("bal"), ccy));
                }).list();

        List<CountryCash> byCountry = jdbc.sql("""
                SELECT b.country_code AS country, ce.currency AS currency,
                       SUM(CASE WHEN ce.direction = 'IN' THEN ce.amount ELSE -ce.amount END) AS bal
                FROM cash_entries ce
                JOIN branches b ON b.id = ce.branch_id AND b.company_id = ce.company_id
                WHERE ce.company_id = :c AND ce.branch_id IN (:ids)
                GROUP BY b.country_code, ce.currency ORDER BY b.country_code, ce.currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    return new CountryCash(rs.getString("country"), ccy, ReportDtos.money(rs.getBigDecimal("bal"), ccy));
                }).list();

        List<CountryStock> stockByCountry = jdbc.sql("""
                SELECT b.country_code AS country,
                       SUM(CASE WHEN e.direction = 'IN' THEN e.weight_grams ELSE -e.weight_grams END) AS weight,
                       SUM(CASE WHEN e.direction = 'IN' THEN e.fine_grams ELSE -e.fine_grams END) AS fine
                FROM gold_stock_entries e
                JOIN branches b ON b.id = e.branch_id AND b.company_id = e.company_id
                WHERE e.company_id = :c AND e.branch_id IN (:ids)
                GROUP BY b.country_code ORDER BY b.country_code
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .query((rs, i) -> new CountryStock(rs.getString("country"),
                        ReportDtos.grams(rs.getBigDecimal("weight")), ReportDtos.grams(rs.getBigDecimal("fine"))))
                .list();
        StockTotal total = new StockTotal(
                stockByCountry.stream().map(CountryStock::weightGrams).reduce(ZERO, BigDecimal::add),
                stockByCountry.stream().map(CountryStock::fineGrams).reduce(ZERO, BigDecimal::add));

        List<BranchCash> negative = jdbc.sql("""
                SELECT b.id AS branch_id, b.name AS branch_name, ce.currency AS currency,
                       SUM(CASE WHEN ce.direction = 'IN' THEN ce.amount ELSE -ce.amount END) AS bal
                FROM cash_entries ce
                JOIN branches b ON b.id = ce.branch_id AND b.company_id = ce.company_id
                WHERE ce.company_id = :c AND ce.branch_id IN (:ids)
                GROUP BY b.id, b.name, ce.currency
                HAVING SUM(CASE WHEN ce.direction = 'IN' THEN ce.amount ELSE -ce.amount END) < 0
                ORDER BY b.name, ce.currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .query((rs, i) -> {
                    String ccy = rs.getString("currency");
                    return new BranchCash(rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), ccy,
                            ReportDtos.money(rs.getBigDecimal("bal"), ccy));
                }).list();

        return new ConsolidatedReport(byCurrency, byCountry, total, stockByCountry, negative);
    }

    /** Ce que chaque bureau destinataire a remis pour le compte de chaque bureau d'origine. */
    @Transactional(readOnly = true)
    public List<PositionRow> position(AuthUser me) {
        Scope s = scope(me);
        if (s.branchIds().isEmpty()) return List.of();
        return jdbc.sql("""
                SELECT t.origin_branch_id AS o_id, ob.name AS o_name, t.destination_branch_id AS d_id, db.name AS d_name,
                       t.origin_currency AS o_ccy, t.destination_currency AS d_ccy, COUNT(*) AS n,
                       SUM(t.net_amount) AS net_origin, SUM(t.destination_amount) AS dest_amount,
                       COALESCE(SUM(p.paid), 0) AS paid
                FROM transfers t
                JOIN branches ob ON ob.id = t.origin_branch_id AND ob.company_id = t.company_id
                JOIN branches db ON db.id = t.destination_branch_id AND db.company_id = t.company_id
                LEFT JOIN (SELECT transfer_id, SUM(amount) AS paid FROM transfer_payouts GROUP BY transfer_id) p
                       ON p.transfer_id = t.id
                WHERE t.company_id = :c
                  AND (t.origin_branch_id IN (:ids) OR t.destination_branch_id IN (:ids))
                  AND t.status IN ('TRANSMITTED', 'IN_CONTROL', 'READY_TO_PAY', 'PARTIALLY_PAID', 'COMPLETED',
                                   'BLOCKED_COMPLIANCE')
                GROUP BY t.origin_branch_id, ob.name, t.destination_branch_id, db.name,
                         t.origin_currency, t.destination_currency
                ORDER BY ob.name, db.name, t.origin_currency, t.destination_currency
                """)
                .param("c", s.companyId()).param("ids", s.branchIds())
                .query((rs, i) -> {
                    String oc = rs.getString("o_ccy"), dc = rs.getString("d_ccy");
                    BigDecimal dest = rs.getBigDecimal("dest_amount"), paid = rs.getBigDecimal("paid");
                    return new PositionRow(rs.getObject("o_id", UUID.class), rs.getString("o_name"),
                            rs.getObject("d_id", UUID.class), rs.getString("d_name"), oc, dc, rs.getLong("n"),
                            ReportDtos.money(rs.getBigDecimal("net_origin"), oc), ReportDtos.money(dest, dc),
                            ReportDtos.money(paid, dc), ReportDtos.money(dest.subtract(paid), dc));
                }).list();
    }

    // ======================= exports CSV (journalisés) =======================

    @Transactional
    public CsvFile exportActivity(AuthUser me, LocalDate from, LocalDate to) {
        ActivityReport r = activity(me, from, to);
        List<List<Object>> rows = new ArrayList<>();
        r.goldPurchases().forEach(x -> rows.add(Arrays.asList("achats_or", x.branchName(), x.currency(), x.count(),
                null, x.gross(), x.commission(), x.net(), null)));
        r.outgoingTransfers().forEach(x -> rows.add(Arrays.asList("transferts_emis", x.branchName(), x.currency(),
                x.count(), x.completed(), x.principal(), x.fees(), null, x.avgCompletionMinutes())));
        r.payouts().forEach(x -> rows.add(Arrays.asList("remises", x.branchName(), x.currency(), x.count(),
                null, x.amount(), null, null, null)));
        return csv("activite-" + r.from() + "_" + r.to(), "activity", me,
                List.of("section", "branch", "currency", "operations", "completed", "total", "fees_or_commission",
                        "net", "avg_completion_minutes"), rows);
    }

    @Transactional
    public CsvFile exportDaily(AuthUser me, UUID branchId, LocalDate date) {
        DailyReport r = daily(me, branchId, date);
        List<List<Object>> rows = new ArrayList<>();
        for (CurrencyDay d : r.currencies()) {
            rows.add(Arrays.asList(d.currency(), "ouverture", null, d.opening(), null));
            d.movements().forEach(m -> rows.add(Arrays.asList(d.currency(), m.entryType(), m.direction(),
                    m.total(), m.count())));
            rows.add(Arrays.asList(d.currency(), "cloture", null, d.closing(), null));
        }
        return csv("caisse-" + r.branchName().replaceAll("[^A-Za-z0-9]", "_") + "-" + r.date(), "daily", me,
                List.of("currency", "line", "direction", "amount", "count"), rows);
    }

    @Transactional
    public CsvFile exportPosition(AuthUser me) {
        List<List<Object>> rows = position(me).stream().map(p -> Arrays.<Object>asList(p.originBranchName(),
                p.destinationBranchName(), p.originCurrency(), p.destinationCurrency(), p.transferCount(),
                p.netAtOrigin(), p.destinationAmount(), p.dueToDestination(), p.remainingToPay())).toList();
        return csv("position-inter-bureaux", "position", me,
                List.of("origin_branch", "destination_branch", "origin_currency", "destination_currency",
                        "transfers", "net_at_origin", "destination_amount", "due_to_destination", "remaining_to_pay"),
                rows);
    }

    // ======================= interne =======================

    private CsvFile csv(String name, String report, AuthUser me, List<String> header, List<List<Object>> rows) {
        audit.record(access.requireCompany(me), me.userId(), "REPORT_EXPORTED", "REPORT", UUID.randomUUID(),
                Map.of("report", report, "rows", rows.size()));
        return new CsvFile(name + ".csv", CsvWriter.write(header, rows));
    }

    private Scope scope(AuthUser me) {
        UUID companyId = access.requireCompany(me);
        return new Scope(companyId, access.accessibleBranchIds(me));
    }

    private Period period(LocalDate from, LocalDate to) {
        LocalDate t = to != null ? to : LocalDate.now(ZoneOffset.UTC);
        LocalDate f = from != null ? from : t.minusDays(30);
        if (f.isAfter(t)) throw bad("La date de début doit précéder la date de fin");
        if (ChronoUnit.DAYS.between(f, t) > 366) throw bad("Période limitée à 366 jours");
        return new Period(f, t, f.atStartOfDay(ZoneOffset.UTC).toInstant(),
                t.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    private Map<UUID, String> names(UUID companyId) {
        return branches.findByCompanyId(companyId).stream().collect(Collectors.toMap(Branch::getId, Branch::getName));
    }

    private static OffsetDateTime ts(Instant i) {
        return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
    }

    private static ResponseStatusException bad(String m) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, m);
    }
}