package com.goldsaas.gold_saas.purchase;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.common.NumberSequenceService;
import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.customer.Customer;
import com.goldsaas.gold_saas.customer.CustomerService;
import com.goldsaas.gold_saas.customer.KycStatus;
import com.goldsaas.gold_saas.ledger.CashEntryType;
import com.goldsaas.gold_saas.ledger.CashLedgerService;
import com.goldsaas.gold_saas.ledger.GoldStockService;
import com.goldsaas.gold_saas.pricing.PricingDtos.SimulationRequest;
import com.goldsaas.gold_saas.pricing.PricingService;
import com.goldsaas.gold_saas.purchase.PurchaseDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GoldPurchaseService {
    /** Durée de validité d'un devis (à rendre paramétrable plus tard). */
    private static final Duration QUOTE_VALIDITY = Duration.ofMinutes(30);

    private final GoldPurchaseRepository purchases;
    private final GoldQuoteRepository quotes;
    private final SettlementLineRepository lines;
    private final CustomerService customerService;
    private final PricingService pricing;
    private final AccessService access;
    private final NumberSequenceService numbers;
    private final AuditService audit;
    private final GoldStockService stock;
    private final CashLedgerService cash;

    @Transactional
    public PurchaseDto create(AuthUser me, String idempotencyKey, CreatePurchaseRequest r) {
        UUID companyId = access.requireCompany(me);
        Customer customer = customerService.getAccessible(me, r.customerId());   // tenant + agence

        if (idempotencyKey != null) {
            Optional<GoldPurchase> existing =
                    purchases.findByCompanyIdAndCreatedByAndIdempotencyKey(companyId, me.userId(), idempotencyKey);
            if (existing.isPresent()) return toDto(existing.get());              // requête rejouée : même résultat
        }

        GoldPurchase p = new GoldPurchase();
        p.setCompanyId(companyId);
        p.setBranchId(customer.getBranchId());
        p.setCustomerId(customer.getId());
        p.setReference(numbers.next(companyId, "GLD"));
        p.setStatus(PurchaseStatus.QUOTE_PRESENTED);
        p.setCurrentQuoteNo(1);
        p.setIdempotencyKey(idempotencyKey);
        p.setCreatedBy(me.userId());
        p = purchases.saveAndFlush(p);

        quotes.save(buildQuote(me, p, 1, r.quote()));
        audit.record(companyId, me.userId(), "GOLD_PURCHASE_CREATED", "GOLD_PURCHASE", p.getId(),
                Map.of("reference", p.getReference(), "quoteNo", 1));
        return toDto(p);
    }

    @Transactional
    public PurchaseDto requote(AuthUser me, UUID id, QuoteInput in) {
        GoldPurchase p = load(me, id, true);
        if (p.getStatus() != PurchaseStatus.QUOTE_PRESENTED && p.getStatus() != PurchaseStatus.REFUSED) {
            throw conflict("Ce dossier n'accepte plus de nouveau devis");
        }
        GoldQuote current = quotes.findByPurchaseIdAndQuoteNo(p.getId(), p.getCurrentQuoteNo()).orElseThrow();
        if (current.getStatus() == QuoteStatus.PRESENTED) current.setStatus(QuoteStatus.SUPERSEDED);

        int no = p.getCurrentQuoteNo() + 1;
        quotes.save(buildQuote(me, p, no, in));
        p.setCurrentQuoteNo(no);
        p.setStatus(PurchaseStatus.QUOTE_PRESENTED);
        purchases.saveAndFlush(p);

        audit.record(p.getCompanyId(), me.userId(), "GOLD_QUOTE_CREATED", "GOLD_PURCHASE", p.getId(),
                Map.of("quoteNo", no));
        return toDto(p);
    }

    @Transactional
    public PurchaseDto decide(AuthUser me, UUID id, DecisionRequest r) {
        GoldPurchase p = load(me, id, true);
        if (p.getStatus() != PurchaseStatus.QUOTE_PRESENTED) throw conflict("Aucun devis en attente de décision");
        if (r.quoteNo() != p.getCurrentQuoteNo()) throw conflict("Ce devis n'est plus le devis courant");
        GoldQuote q = quotes.findByPurchaseIdAndQuoteNo(p.getId(), r.quoteNo()).orElseThrow();
        Instant now = Instant.now();

        if (r.decision() == Decision.ACCEPTED) {
            if (r.mode() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mode d'acceptation est obligatoire");
            }
            if (now.isAfter(q.getExpiresAt())) throw conflict("Devis expiré : générez un nouveau devis");
            Customer customer = customerService.getAccessible(me, p.getCustomerId());
            if (customer.getKycStatus() != KycStatus.VERIFIED) {
                throw new ResponseStatusException(HttpStatus.valueOf(422), "KYC du client non vérifié");
            }
            q.setStatus(QuoteStatus.ACCEPTED);
            p.setStatus(PurchaseStatus.ACCEPTED);
            stock.receive(p.getCompanyId(), p.getBranchId(), p.getId(), q.getWeightGrams(), q.getFineGoldGrams(),
                    me.userId());
            if (q.getFeeToPay().signum() > 0) {                       // commission payée séparément : le client la verse
                cash.in(p.getCompanyId(), p.getBranchId(), q.getPayoutCurrency(), q.getFeeToPay(),
                        CashEntryType.GOLD_PURCHASE_FEE, "GOLD_PURCHASE", p.getId(),
                        "Commission payée séparément " + p.getReference(), me.userId());
            }
        } else {
            q.setStatus(QuoteStatus.REFUSED);
            p.setStatus(PurchaseStatus.REFUSED);
        }
        q.setDecidedAt(now);
        q.setDecisionRecordedBy(me.userId());
        q.setAcceptanceMode(r.mode());
        q.setAcceptanceReference(r.reference());
        purchases.saveAndFlush(p);

        audit.record(p.getCompanyId(), me.userId(), "GOLD_QUOTE_" + r.decision().name(), "GOLD_PURCHASE", p.getId(),
                Map.of("quoteNo", r.quoteNo(), "contentHash", q.getContentHash()));
        return toDto(p);
    }

    @Transactional(readOnly = true)
    public PurchaseDto get(AuthUser me, UUID id) {
        return toDto(load(me, id, false));
    }

    @Transactional(readOnly = true)
    public PageDto<PurchaseSummary> list(AuthUser me, int page, int size) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> branches = access.accessibleBranchIds(me);
        int p = Math.max(page, 0), s = Math.min(Math.max(size, 1), 100);
        if (branches.isEmpty()) return PageDto.empty(p, s);
        Page<GoldPurchase> res = purchases.findByCompanyIdAndBranchIdIn(companyId, branches,
                PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageDto.of(res, PurchaseSummary::from);
    }

    // ---------- interne ----------

    /** Charge un dossier du tenant et d'un bureau accessible (404 sinon). */
    public GoldPurchase load(AuthUser me, UUID id, boolean forUpdate) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        Optional<GoldPurchase> found = forUpdate
                ? purchases.findForUpdate(id, companyId)
                : purchases.findByIdAndCompanyId(id, companyId);
        return found.filter(p -> allowed.contains(p.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private GoldQuote buildQuote(AuthUser me, GoldPurchase p, int no, QuoteInput in) {
        var sim = pricing.simulate(me, new SimulationRequest(
                p.getBranchId(), in.weightGrams(), in.carats(), in.fineness(), in.payoutCurrency()));
        var v = sim.valuation();
        Instant now = Instant.now();

        GoldQuote q = new GoldQuote();
        q.setCompanyId(p.getCompanyId());
        q.setPurchaseId(p.getId());
        q.setQuoteNo(no);
        q.setStatus(QuoteStatus.PRESENTED);
        q.setWeightGrams(in.weightGrams());
        q.setCarats(in.carats());
        q.setFineness(in.fineness());
        q.setPurity(sim.purityUsed());
        q.setTestMethod(in.testMethod());
        q.setObservations(in.observations());
        q.setFineGoldGrams(v.fineGoldGrams());
        q.setPricePerGramPure(v.pricePerGramPure());
        q.setPriceCurrency(v.priceCurrency());
        q.setGrossInPriceCurrency(v.grossInPriceCurrency());
        q.setFxRate(v.fxRate());
        q.setPayoutCurrency(v.payoutCurrency());
        q.setGrossValue(v.grossValue());
        q.setCommissionPercent(v.commissionPercent());
        q.setCommissionMode(v.commissionMode());
        q.setCommissionAmount(v.commissionAmount());
        q.setNetPayable(v.netPayable());
        q.setFeeToPay(v.feeToPay());
        q.setGoldRateId(sim.goldQuoteId());
        q.setFxRateId(sim.fxRateId());
        q.setCommissionPolicyId(sim.commissionPolicyId());
        q.setPresentedBy(me.userId());
        q.setPresentedAt(now);
        q.setExpiresAt(now.plus(QUOTE_VALIDITY));
        q.setContentHash(hash(p, q));
        return q;
    }

    /** Empreinte des éléments financiers du devis : preuve de ce qui a été présenté au client. */
    private String hash(GoldPurchase p, GoldQuote q) {
        String canonical = String.join("|",
                p.getReference(), String.valueOf(q.getQuoteNo()),
                q.getWeightGrams().toPlainString(), q.getPurity().toPlainString(),
                q.getGoldRateId().toString(), q.getFxRateId() == null ? "-" : q.getFxRateId().toString(),
                q.getCommissionPolicyId().toString(),
                q.getGrossValue().toPlainString(), q.getCommissionAmount().toPlainString(),
                q.getNetPayable().toPlainString(), q.getPayoutCurrency(), q.getExpiresAt().toString());
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    PurchaseDto toDto(GoldPurchase p) {
        var quoteList = quotes.findByPurchaseIdAndCompanyIdOrderByQuoteNoAsc(p.getId(), p.getCompanyId())
                .stream().map(QuoteDto::from).toList();
        var lineList = lines.findByPurchaseIdAndCompanyIdOrderByCreatedAtAsc(p.getId(), p.getCompanyId())
                .stream().map(LineDto::from).toList();
        return new PurchaseDto(p.getId(), p.getReference(), p.getBranchId(), p.getCustomerId(),
                p.getStatus(), p.getCreatedAt(), p.getCurrentQuoteNo(), quoteList, lineList);
    }

    private ResponseStatusException conflict(String m) {
        return new ResponseStatusException(HttpStatus.CONFLICT, m);
    }
}