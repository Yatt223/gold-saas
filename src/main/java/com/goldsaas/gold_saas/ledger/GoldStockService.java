package com.goldsaas.gold_saas.ledger;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.ledger.LedgerDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GoldStockService {
    private final GoldStockEntryRepository entries;
    private final BranchRepository branches;
    private final AccessService access;
    private final AuditService audit;
    private final JdbcClient jdbc;

    /** L'or entre en stock à l'acceptation du devis. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void receive(UUID companyId, UUID branchId, UUID purchaseId, BigDecimal weight, BigDecimal fine, UUID actor) {
        doPost(companyId, branchId, LedgerDirection.IN, weight, fine, StockEntryType.PURCHASE_RECEIVED,
                "GOLD_PURCHASE", purchaseId, null, "Or reçu à l'acceptation du devis", actor);
    }

    /** Dossier annulé après acceptation : l'or est restitué au client (sans effet s'il n'y a pas eu d'acceptation). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelPurchase(UUID companyId, UUID purchaseId, UUID actor) {
        entries.findBySourceTypeAndSourceIdAndEntryType("GOLD_PURCHASE", purchaseId, StockEntryType.PURCHASE_RECEIVED)
                .ifPresent(o -> {
                    if (entries.existsByReversalOf(o.getId())) return;
                    doPost(o.getCompanyId(), o.getBranchId(), LedgerDirection.OUT, o.getWeightGrams(),
                            o.getFineGrams(), StockEntryType.PURCHASE_CANCELLED, "GOLD_PURCHASE", purchaseId,
                            o.getId(), "Or restitué : dossier annulé", actor);
                });
    }

    @Transactional
    public StockEntryDto dispatch(AuthUser me, DispatchRequest r) {
        UUID companyId = access.requireCompany(me);
        access.requireBranchForWrite(me, r.branchId());
        if (r.fineGrams().compareTo(r.weightGrams()) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'or fin ne peut pas dépasser le poids");
        }
        GoldStockEntry e = doPost(companyId, r.branchId(), LedgerDirection.OUT, r.weightGrams(), r.fineGrams(),
                StockEntryType.DISPATCH, "MANUAL", null, null, r.reason().trim(), me.userId());
        audit.record(companyId, me.userId(), "GOLD_STOCK_DISPATCHED", "GOLD_STOCK_ENTRY", e.getId(),
                Map.of("weightGrams", r.weightGrams().toPlainString(), "fineGrams", r.fineGrams().toPlainString()));
        return StockEntryDto.from(e);
    }

    @Transactional(readOnly = true)
    public List<StockBalanceDto> balances(AuthUser me) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        if (allowed.isEmpty()) return List.of();
        Map<UUID, String> names = branches.findByCompanyId(companyId).stream()
                .collect(Collectors.toMap(Branch::getId, Branch::getName));
        return entries.balances(companyId, allowed, LedgerDirection.IN).stream()
                .map(b -> StockBalanceDto.of(b, names.get(b.branchId()))).toList();
    }

    @Transactional(readOnly = true)
    public PageDto<StockEntryDto> journal(AuthUser me, UUID branchId, int page, int size) {
        UUID companyId = access.requireCompany(me);
        if (!access.accessibleBranchIds(me).contains(branchId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Page<GoldStockEntry> res = entries.findByCompanyIdAndBranchIdOrderByCreatedAtDesc(companyId, branchId,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return PageDto.of(res, StockEntryDto::from);
    }

    // ---------- interne ----------

    private GoldStockEntry doPost(UUID companyId, UUID branchId, LedgerDirection direction, BigDecimal weight,
                                  BigDecimal fine, StockEntryType type, String sourceType, UUID sourceId,
                                  UUID reversalOf, String reason, UUID actor) {
        jdbc.sql("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:k)) AS l) t")
                .param("k", "stock:" + companyId + ":" + branchId)
                .query(Integer.class).single();

        if (direction == LedgerDirection.OUT) {                       // jamais de stock négatif
            StockBalance cur = entries.balances(companyId, List.of(branchId), LedgerDirection.IN).stream()
                    .findFirst().orElse(new StockBalance(branchId, BigDecimal.ZERO, BigDecimal.ZERO));
            if (cur.weightGrams().compareTo(weight) < 0 || cur.fineGrams().compareTo(fine) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock d'or insuffisant dans ce bureau");
            }
        }
        GoldStockEntry e = new GoldStockEntry();
        e.setCompanyId(companyId);
        e.setBranchId(branchId);
        e.setDirection(direction);
        e.setWeightGrams(weight);
        e.setFineGrams(fine);
        e.setEntryType(type);
        e.setSourceType(sourceType);
        e.setSourceId(sourceId);
        e.setReversalOf(reversalOf);
        e.setReason(reason);
        e.setCreatedBy(actor);
        return entries.saveAndFlush(e);
    }
}