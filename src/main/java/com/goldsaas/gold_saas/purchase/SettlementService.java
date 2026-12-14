package com.goldsaas.gold_saas.purchase;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.customer.BeneficiaryService;
import com.goldsaas.gold_saas.customer.Customer;
import com.goldsaas.gold_saas.customer.CustomerService;
import com.goldsaas.gold_saas.customer.KycStatus;
import com.goldsaas.gold_saas.ledger.CashEntryType;
import com.goldsaas.gold_saas.ledger.CashLedgerService;
import com.goldsaas.gold_saas.ledger.GoldStockService;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import com.goldsaas.gold_saas.purchase.PurchaseDtos.LineRequest;
import com.goldsaas.gold_saas.purchase.PurchaseDtos.PurchaseDto;
import com.goldsaas.gold_saas.purchase.PurchaseDtos.SettlementRequest;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SettlementService {
    private final GoldPurchaseService purchaseService;
    private final GoldPurchaseRepository purchases;
    private final GoldQuoteRepository quotes;
    private final SettlementLineRepository lines;
    private final CustomerService customerService;
    private final BeneficiaryService beneficiaryService;
    private final BranchRepository branches;
    private final AuditService audit;
    private final CashLedgerService cash;
    private final GoldStockService stock;

    @Transactional
    public PurchaseDto plan(AuthUser me, UUID id, SettlementRequest r) {
        GoldPurchase p = purchaseService.load(me, id, true);          // tenant + bureau + verrou
        if (p.getStatus() != PurchaseStatus.ACCEPTED && p.getStatus() != PurchaseStatus.SETTLING) {
            throw conflict("Le devis doit être accepté avant le règlement");
        }
        GoldQuote q = quotes.findByPurchaseIdAndQuoteNo(p.getId(), p.getCurrentQuoteNo()).orElseThrow();
        if (q.getStatus() != QuoteStatus.ACCEPTED) throw conflict("Le devis courant n'est pas accepté");

        Customer customer = customerService.getAccessible(me, p.getCustomerId());
        if (customer.getKycStatus() != KycStatus.VERIFIED) throw unprocessable("KYC du client non vérifié");

        List<SettlementLine> existing =
                lines.findByPurchaseIdAndCompanyIdOrderByCreatedAtAsc(p.getId(), p.getCompanyId());
        if (existing.stream().anyMatch(l -> l.getStatus() == LineStatus.PAID)) {
            throw conflict("Un paiement a déjà été effectué : le règlement ne peut plus être modifié");
        }
        if (existing.stream().anyMatch(l -> l.getStatus() == LineStatus.TRANSFER_CREATED
                || l.getStatus() == LineStatus.TRANSFERRED)) {
            throw conflict("Un transfert existe déjà : annulez-le avant de modifier le règlement");
        }

        String currency = q.getPayoutCurrency();
        int scale = CurrencyRules.scale(currency);
        BigDecimal total = BigDecimal.ZERO;
        List<SettlementLine> fresh = new ArrayList<>();

        for (LineRequest lr : r.lines()) {
            if (lr.amount().scale() > scale) {
                throw bad("Montant invalide : " + scale + " décimale(s) maximum en " + currency);
            }
            if (lr.kind() == SettlementKind.TRANSFER) {
                if (lr.beneficiaryId() == null || lr.destinationBranchId() == null) {
                    throw bad("Un transfert exige un bénéficiaire et un bureau destinataire");
                }
                beneficiaryService.getAccessible(me, p.getCustomerId(), lr.beneficiaryId());   // 404 si pas à ce client
                Branch dest = branches.findByIdAndCompanyId(lr.destinationBranchId(), p.getCompanyId())
                        .filter(b -> "ACTIVE".equals(b.getStatus()))
                        .orElseThrow(() -> bad("Bureau destinataire inconnu"));
                if (dest.getId().equals(p.getBranchId())) {
                    throw bad("Le bureau destinataire doit être différent du bureau d'origine");
                }
            } else if (lr.beneficiaryId() != null || lr.destinationBranchId() != null) {
                throw bad("Un règlement en espèces n'a ni bénéficiaire ni bureau destinataire");
            }

            SettlementLine l = new SettlementLine();
            l.setCompanyId(p.getCompanyId());
            l.setPurchaseId(p.getId());
            l.setQuoteId(q.getId());
            l.setKind(lr.kind());
            l.setAmount(lr.amount().setScale(scale, RoundingMode.UNNECESSARY));
            l.setCurrency(currency);
            l.setBeneficiaryId(lr.beneficiaryId());
            l.setDestinationBranchId(lr.destinationBranchId());
            l.setStatus(lr.kind() == SettlementKind.CASH ? LineStatus.PLANNED : LineStatus.AWAITING_TRANSFER);
            l.setCreatedBy(me.userId());
            fresh.add(l);
            total = total.add(lr.amount());
        }

        if (total.compareTo(q.getNetPayable()) != 0) {
            throw bad("La somme des lignes (" + plain(total, currency) + ") doit être égale au net à régler ("
                    + plain(q.getNetPayable(), currency) + " " + currency + ")");
        }

        existing.forEach(l -> l.setStatus(LineStatus.CANCELLED));    // l'ancien plan est conservé, annulé
        lines.saveAll(fresh);
        p.setStatus(PurchaseStatus.SETTLING);
        purchases.saveAndFlush(p);

        audit.record(p.getCompanyId(), me.userId(), "SETTLEMENT_PLANNED", "GOLD_PURCHASE", p.getId(),
                Map.of("lineCount", fresh.size(), "total", plain(total, currency), "currency", currency));
        return purchaseService.toDto(p);
    }

    @Transactional
    public PurchaseDto payCash(AuthUser me, UUID id, UUID lineId) {
        GoldPurchase p = purchaseService.load(me, id, true);
        if (p.getStatus() != PurchaseStatus.SETTLING) throw conflict("Le dossier n'est pas en cours de règlement");

        SettlementLine l = lines.findByIdAndPurchaseIdAndCompanyId(lineId, p.getId(), p.getCompanyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (l.getKind() != SettlementKind.CASH || l.getStatus() != LineStatus.PLANNED) {
            throw conflict("Cette ligne ne peut pas être payée");
        }
        l.setStatus(LineStatus.PAID);
        l.setPaidBy(me.userId());
        l.setPaidAt(Instant.now());
        lines.saveAndFlush(l);
        cash.out(p.getCompanyId(), p.getBranchId(), l.getCurrency(), l.getAmount(), CashEntryType.GOLD_PURCHASE_PAYOUT,
                "SETTLEMENT_LINE", l.getId(), "Règlement espèces " + p.getReference(), me.userId());

        // le dossier est clos quand toutes les lignes actives sont réglées (espèces payées ou transfert remis)
        boolean allDone = lines.findByPurchaseIdAndCompanyIdOrderByCreatedAtAsc(p.getId(), p.getCompanyId())
                .stream().filter(x -> x.getStatus() != LineStatus.CANCELLED)
                .allMatch(x -> x.getStatus() == LineStatus.PAID || x.getStatus() == LineStatus.TRANSFERRED);
        if (allDone) p.setStatus(PurchaseStatus.COMPLETED);
        purchases.saveAndFlush(p);

        audit.record(p.getCompanyId(), me.userId(), "SETTLEMENT_CASH_PAID", "GOLD_PURCHASE", p.getId(),
                Map.of("lineId", l.getId().toString(), "amount", plain(l.getAmount(), l.getCurrency()),
                        "currency", l.getCurrency(), "completed", allDone));
        return purchaseService.toDto(p);
    }

    @Transactional
    public PurchaseDto cancel(AuthUser me, UUID id, String reason) {
        GoldPurchase p = purchaseService.load(me, id, true);
        if (p.getStatus() == PurchaseStatus.CANCELLED || p.getStatus() == PurchaseStatus.COMPLETED) {
            throw conflict("Ce dossier est déjà clôturé");
        }
        List<SettlementLine> ls = lines.findByPurchaseIdAndCompanyIdOrderByCreatedAtAsc(p.getId(), p.getCompanyId());
        if (ls.stream().anyMatch(l -> l.getStatus() == LineStatus.PAID || l.getStatus() == LineStatus.TRANSFERRED)) {
            throw conflict("Un paiement a déjà été effectué : annulation impossible sans contrepassation");
        }
        if (ls.stream().anyMatch(l -> l.getStatus() == LineStatus.TRANSFER_CREATED)) {
            throw conflict("Un transfert est en cours : annulez-le avant d'annuler le dossier");
        }
        ls.forEach(l -> l.setStatus(LineStatus.CANCELLED));
        p.setStatus(PurchaseStatus.CANCELLED);
        p.setCancelReason(reason.trim());
        purchases.saveAndFlush(p);
        stock.cancelPurchase(p.getCompanyId(), p.getId(), me.userId());
        cash.reverseIfPresent("GOLD_PURCHASE", p.getId(), CashEntryType.GOLD_PURCHASE_FEE,
                CashEntryType.GOLD_FEE_REFUND, "Annulation du dossier " + p.getReference(), me.userId());

        audit.record(p.getCompanyId(), me.userId(), "GOLD_PURCHASE_CANCELLED", "GOLD_PURCHASE", p.getId(), Map.of());
        return purchaseService.toDto(p);
    }

    private static String plain(BigDecimal v, String currency) {
        return v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP).toPlainString();
    }

    private static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private static ResponseStatusException conflict(String m) { return new ResponseStatusException(HttpStatus.CONFLICT, m); }
    private static ResponseStatusException unprocessable(String m) { return new ResponseStatusException(HttpStatus.valueOf(422), m); }
}