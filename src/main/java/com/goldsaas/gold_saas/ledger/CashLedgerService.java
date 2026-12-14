package com.goldsaas.gold_saas.ledger;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.ledger.LedgerDtos.*;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class CashLedgerService {
    private final CashEntryRepository entries;
    private final CashCountRepository counts;
    private final BranchRepository branches;
    private final AccessService access;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final boolean enforceSufficientBalance;

    public CashLedgerService(CashEntryRepository entries, CashCountRepository counts, BranchRepository branches,
                             AccessService access, AuditService audit, JdbcClient jdbc,
                             @Value("${app.cash.enforce-sufficient-balance:false}") boolean enforceSufficientBalance) {
        this.entries = entries;
        this.counts = counts;
        this.branches = branches;
        this.access = access;
        this.audit = audit;
        this.jdbc = jdbc;
        this.enforceSufficientBalance = enforceSufficientBalance;
    }

    public record Posting(UUID companyId, UUID branchId, String currency, LedgerDirection direction,
                          BigDecimal amount, CashEntryType type, String sourceType, UUID sourceId,
                          UUID reversalOf, String reason, UUID actorId, boolean allowNegative) {}

    // ---------- appelé par les autres modules, dans leur transaction ----------

    @Transactional(propagation = Propagation.MANDATORY)
    public CashEntry in(UUID companyId, UUID branchId, String currency, BigDecimal amount, CashEntryType type,
                        String sourceType, UUID sourceId, String reason, UUID actor) {
        return doPost(new Posting(companyId, branchId, currency, LedgerDirection.IN, amount, type,
                sourceType, sourceId, null, reason, actor, false));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public CashEntry out(UUID companyId, UUID branchId, String currency, BigDecimal amount, CashEntryType type,
                         String sourceType, UUID sourceId, String reason, UUID actor) {
        return doPost(new Posting(companyId, branchId, currency, LedgerDirection.OUT, amount, type,
                sourceType, sourceId, null, reason, actor, false));
    }

    /** Contrepasse l'écriture d'origine, si elle existe et n'a pas déjà été contrepassée. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reverseIfPresent(String sourceType, UUID sourceId, CashEntryType original,
                                 CashEntryType reversal, String reason, UUID actor) {
        entries.findBySourceTypeAndSourceIdAndEntryType(sourceType, sourceId, original).ifPresent(o -> {
            if (entries.existsByReversalOf(o.getId())) return;
            doPost(new Posting(o.getCompanyId(), o.getBranchId(), o.getCurrency(),
                    o.getDirection() == LedgerDirection.IN ? LedgerDirection.OUT : LedgerDirection.IN,
                    o.getAmount(), reversal, sourceType, sourceId, o.getId(), reason, actor, false));
        });
    }

    // ---------- API ----------

    @Transactional
    public CashEntryDto movement(AuthUser me, CashMovementRequest r) {
        UUID companyId = access.requireCompany(me);
        access.requireBranchForWrite(me, r.branchId());
        String currency = checkedCurrency(r.currency(), r.amount());
        boolean funding = r.type() == CashMovementType.FUNDING;

        CashEntry e = doPost(new Posting(companyId, r.branchId(), currency,
                funding ? LedgerDirection.IN : LedgerDirection.OUT, r.amount(),
                CashEntryType.valueOf(r.type().name()), "MANUAL", null, null, r.reason().trim(), me.userId(), false));
        audit.record(companyId, me.userId(), "CASH_" + r.type().name(), "CASH_ENTRY", e.getId(),
                Map.of("currency", currency, "amount", plain(e.getAmount(), currency)));
        return CashEntryDto.from(e);
    }

    /** Comptage : l'écart avec le solde théorique est constaté et posé en écriture d'ajustement. */
    @Transactional
    public CashCountDto count(AuthUser me, CashCountRequest r) {
        UUID companyId = access.requireCompany(me);
        access.requireBranchForWrite(me, r.branchId());
        String currency = checkedCurrency(r.currency(), r.countedAmount());
        int scale = CurrencyRules.scale(currency);

        lock(companyId, r.branchId(), currency);
        BigDecimal expected = balanceOf(companyId, r.branchId(), currency).setScale(scale, RoundingMode.UNNECESSARY);
        BigDecimal counted = r.countedAmount().setScale(scale, RoundingMode.UNNECESSARY);
        BigDecimal variance = counted.subtract(expected);

        CashCount c = new CashCount();
        c.setCompanyId(companyId);
        c.setBranchId(r.branchId());
        c.setCurrency(currency);
        c.setExpectedAmount(expected);
        c.setCountedAmount(counted);
        c.setVariance(variance);
        c.setNote(r.note());
        c.setCountedBy(me.userId());
        c = counts.saveAndFlush(c);

        UUID adjustmentId = null;
        if (variance.signum() != 0) {
            CashEntry entry = doPost(new Posting(
                    companyId,
                    r.branchId(),
                    currency,
                    variance.signum() > 0 ? LedgerDirection.IN : LedgerDirection.OUT,
                    variance.abs(),
                    CashEntryType.COUNT_ADJUSTMENT,
                    "CASH_COUNT",
                    c.getId(),
                    null,
                    "Écart constaté au comptage",
                    me.userId(),
                    true
            ));
            adjustmentId = entry.getId();
        }
        audit.record(companyId, me.userId(), "CASH_COUNTED", "CASH_COUNT", c.getId(),
                Map.of("currency", currency, "variance", plain(variance, currency)));
        return CashCountDto.of(c, adjustmentId);
    }

    @Transactional(readOnly = true)
    public List<CashBalanceDto> balances(AuthUser me) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        if (allowed.isEmpty()) return List.of();
        Map<UUID, String> names = branchNames(companyId);
        return entries.balances(companyId, allowed, LedgerDirection.IN).stream()
                .map(b -> CashBalanceDto.of(b, names.get(b.branchId()))).toList();
    }

    @Transactional(readOnly = true)
    public PageDto<CashEntryDto> journal(AuthUser me, UUID branchId, String currency, int page, int size) {
        UUID companyId = access.requireCompany(me);
        if (!access.accessibleBranchIds(me).contains(branchId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Page<CashEntry> res = entries.findByCompanyIdAndBranchIdAndCurrencyOrderByCreatedAtDesc(companyId, branchId,
                currency, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageDto.of(res, CashEntryDto::from);
    }

    // ---------- interne ----------

    private CashEntry doPost(Posting p) {
        int scale = CurrencyRules.scale(p.currency());
        BigDecimal amount = p.amount().setScale(scale, RoundingMode.UNNECESSARY);
        lock(p.companyId(), p.branchId(), p.currency());      // sérialise les écritures d'une même caisse

        if (p.direction() == LedgerDirection.OUT && enforceSufficientBalance && !p.allowNegative()) {
            BigDecimal balance = balanceOf(p.companyId(), p.branchId(), p.currency());
            if (balance.compareTo(amount) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Caisse insuffisante : solde " + plain(balance, p.currency()) + " " + p.currency());
            }
        }
        CashEntry e = new CashEntry();
        e.setCompanyId(p.companyId());
        e.setBranchId(p.branchId());
        e.setCurrency(p.currency());
        e.setDirection(p.direction());
        e.setAmount(amount);
        e.setEntryType(p.type());
        e.setSourceType(p.sourceType());
        e.setSourceId(p.sourceId());
        e.setReversalOf(p.reversalOf());
        e.setReason(cut(p.reason()));
        e.setCreatedBy(p.actorId());
        return entries.saveAndFlush(e);
    }

    private BigDecimal balanceOf(UUID companyId, UUID branchId, String currency) {
        BigDecimal b = entries.balance(companyId, branchId, currency, LedgerDirection.IN);
        return b == null ? BigDecimal.ZERO : b;
    }

    private void lock(UUID companyId, UUID branchId, String currency) {
        jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:k)) AS l) t")
                .param("k", "cash:" + companyId + ":" + branchId + ":" + currency)
                .query(Integer.class).single();
    }

    private String checkedCurrency(String currency, BigDecimal amount) {
        try {
            if (amount.scale() > CurrencyRules.scale(currency)) {
                throw new IllegalArgumentException("Montant invalide pour la devise " + currency);
            }
            return currency;
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private Map<UUID, String> branchNames(UUID companyId) {
        return branches.findByCompanyId(companyId).stream().collect(Collectors.toMap(Branch::getId, Branch::getName));
    }

    private static String plain(BigDecimal v, String currency) {
        return v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP).toPlainString();
    }

    private static String cut(String s) {
        return s == null ? null : (s.length() > 500 ? s.substring(0, 500) : s);
    }
}