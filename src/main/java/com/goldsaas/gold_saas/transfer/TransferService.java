package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.common.NumberSequenceService;
import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.customer.BeneficiaryService;
import com.goldsaas.gold_saas.customer.Customer;
import com.goldsaas.gold_saas.customer.CustomerService;
import com.goldsaas.gold_saas.customer.KycStatus;
import com.goldsaas.gold_saas.ledger.CashEntryType;
import com.goldsaas.gold_saas.ledger.CashLedgerService;
import com.goldsaas.gold_saas.pricing.CommissionPolicy;
import com.goldsaas.gold_saas.pricing.CommissionPolicyRepository;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import com.goldsaas.gold_saas.pricing.FxService;
import com.goldsaas.gold_saas.pricing.MarketRate;
import com.goldsaas.gold_saas.pricing.ServiceType;
import com.goldsaas.gold_saas.purchase.GoldPurchase;
import com.goldsaas.gold_saas.purchase.GoldPurchaseService;
import com.goldsaas.gold_saas.purchase.LineStatus;
import com.goldsaas.gold_saas.purchase.PurchaseStatus;
import com.goldsaas.gold_saas.purchase.SettlementKind;
import com.goldsaas.gold_saas.purchase.SettlementLine;
import com.goldsaas.gold_saas.purchase.SettlementLineRepository;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import com.goldsaas.gold_saas.transfer.TransferDtos.CreateTransferRequest;
import com.goldsaas.gold_saas.transfer.TransferDtos.TransferDto;
import com.goldsaas.gold_saas.transfer.TransferDtos.TransferSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TransferService {
    private final TransferRepository transfers;
    private final TransferApprovalRepository approvals;
    private final TransferEventRepository events;
    private final ApprovalThresholdRepository thresholds;
    private final CommissionPolicyRepository policies;
    private final FxService fx;
    private final CustomerService customerService;
    private final BeneficiaryService beneficiaryService;
    private final BranchRepository branches;
    private final GoldPurchaseService purchaseService;
    private final SettlementLineRepository lines;
    private final AccessService access;
    private final NumberSequenceService numbers;
    private final AuditService audit;
    private final CashLedgerService cash;
    private final TransferPayoutRepository payouts;

    private static final Set<TransferStatus> CANCELLABLE = EnumSet.of(TransferStatus.PENDING_APPROVAL,
            TransferStatus.TRANSMITTED, TransferStatus.IN_CONTROL, TransferStatus.READY_TO_PAY,
            TransferStatus.BLOCKED_COMPLIANCE);

    // ---------- création ----------

    /** Transfert d'argent pur : le client dépose des espèces, sans or. */
    @Transactional
    public TransferDto createCashTransfer(AuthUser me, String key, CreateTransferRequest r) {
        UUID companyId = access.requireCompany(me);
        Customer customer = customerService.getAccessible(me, r.customerId());      // tenant + bureau
        if (key != null) {
            Optional<Transfer> existing =
                    transfers.findByCompanyIdAndCreatedByAndIdempotencyKey(companyId, me.userId(), key);
            if (existing.isPresent()) return toDto(existing.get());                  // requête rejouée
        }
        requireVerified(customer);
        beneficiaryService.getAccessible(me, customer.getId(), r.beneficiaryId());

        Branch origin = branches.findByIdAndCompanyId(customer.getBranchId(), companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Branch dest = destination(companyId, r.destinationBranchId(), origin);

        Instant now = Instant.now();
        CommissionPolicy policy = policies
                .findFirstByCompanyIdAndBranchIdAndServiceTypeAndValidFromLessThanEqualOrderByValidFromDesc(
                        companyId, origin.getId(), ServiceType.MONEY_TRANSFER, now)
                .or(() -> policies
                        .findFirstByCompanyIdAndBranchIdIsNullAndServiceTypeAndValidFromLessThanEqualOrderByValidFromDesc(
                                companyId, ServiceType.MONEY_TRANSFER, now))
                .orElseThrow(() -> unprocessable("Aucune politique de commission pour les transferts d'argent"));

        Transfer t = build(me, companyId, TransferSource.CASH_DEPOSIT, null, customer, r.beneficiaryId(),
                origin, dest, origin.getBaseCurrency(), r.amount(), policy, r.destinationCurrency(), key);
        return toDto(t);
    }

    /** Transfert issu d'une ligne TRANSFER d'un achat d'or : la commission est déjà dans le devis. */
    @Transactional
    public TransferDto createFromLine(AuthUser me, UUID purchaseId, UUID lineId, String destinationCurrency) {
        GoldPurchase p = purchaseService.load(me, purchaseId, true);                // tenant + bureau + verrou
        if (p.getStatus() != PurchaseStatus.SETTLING) throw conflict("Le dossier n'est pas en cours de règlement");

        SettlementLine l = lines.findByIdAndPurchaseIdAndCompanyId(lineId, p.getId(), p.getCompanyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (l.getKind() != SettlementKind.TRANSFER || l.getStatus() != LineStatus.AWAITING_TRANSFER) {
            throw conflict("Cette ligne ne peut pas donner lieu à un transfert");
        }
        Customer customer = customerService.getAccessible(me, p.getCustomerId());
        requireVerified(customer);

        Branch origin = branches.findByIdAndCompanyId(p.getBranchId(), p.getCompanyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Branch dest = destination(p.getCompanyId(), l.getDestinationBranchId(), origin);
        BigDecimal principal = l.getAmount().setScale(CurrencyRules.scale(l.getCurrency()), RoundingMode.UNNECESSARY);

        Transfer t = build(me, p.getCompanyId(), TransferSource.GOLD_PURCHASE_LINE, l.getId(), customer,
                l.getBeneficiaryId(), origin, dest, l.getCurrency(), principal, null, destinationCurrency, null);
        l.setStatus(LineStatus.TRANSFER_CREATED);
        lines.saveAndFlush(l);
        return toDto(t);
    }

    // ---------- validation ----------

    @Transactional
    public TransferDto decide(AuthUser me, UUID id, ApprovalDecision decision, String reason) {
        Transfer t = load(me, id, true);                                            // tenant + bureau d'origine + verrou
        if (t.getStatus() != TransferStatus.PENDING_APPROVAL) throw conflict("Ce transfert n'est plus en attente de validation");
        if (t.getCreatedBy().equals(me.userId())) {                                  // séparation des tâches
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez pas valider votre propre transfert");
        }
        if (approvals.existsByTransferIdAndApproverId(t.getId(), me.userId())) {
            throw conflict("Vous avez déjà statué sur ce transfert");
        }
        if (decision == ApprovalDecision.REJECTED && (reason == null || reason.isBlank())) {
            throw bad("Motif obligatoire pour un rejet");
        }

        TransferApproval a = new TransferApproval();
        a.setCompanyId(t.getCompanyId());
        a.setTransferId(t.getId());
        a.setApproverId(me.userId());
        a.setDecision(decision);
        a.setReason(reason == null ? null : reason.trim());
        approvals.saveAndFlush(a);

        TransferStatus from = t.getStatus();
        if (decision == ApprovalDecision.REJECTED) {
            t.setStatus(TransferStatus.REJECTED);
            releaseLine(t);
            refundCollection(t, me.userId(), "Transfert rejeté : " + a.getReason());
            event(t, me.userId(), "REJECTED", from, TransferStatus.REJECTED, a.getReason());
        } else {
            event(t, me.userId(), "APPROVED", from, from, null);
            if (approvals.countByTransferIdAndDecision(t.getId(), ApprovalDecision.APPROVED) >= t.getRequiredApprovals()) {
                t.setStatus(TransferStatus.TRANSMITTED);                              // visible du bureau destinataire (6B)
                event(t, me.userId(), "TRANSMITTED", from, TransferStatus.TRANSMITTED, null);
            }
        }
        transfers.saveAndFlush(t);
        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_" + decision.name(), "TRANSFER", t.getId(),
                Map.of("status", t.getStatus().name()));
        return toDto(t);
    }

    @Transactional
    public TransferDto cancel(AuthUser me, UUID id, String reason) {
        Transfer t = load(me, id, true);
        if (!CANCELLABLE.contains(t.getStatus())) throw conflict("Ce transfert ne peut plus être annulé");
        if (!payouts.findByTransferIdAndCompanyIdOrderByPaidAtAsc(t.getId(), t.getCompanyId()).isEmpty()) {
            throw conflict("Des remises ont déjà été effectuées : annulation impossible");
        }
        TransferStatus from = t.getStatus();
        t.setStatus(TransferStatus.CANCELLED);
        releaseLine(t);
        refundCollection(t, me.userId(), "Transfert annulé : " + reason.trim());   // contrepassation de l'encaissement
        transfers.saveAndFlush(t);
        event(t, me.userId(), "CANCELLED", from, TransferStatus.CANCELLED, reason.trim());
        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_CANCELLED", "TRANSFER", t.getId(),
                Map.of("fromStatus", from.name()));
        return toDto(t);
    }

    /** Un dépôt d'espèces rejeté ou annulé est restitué au client : écriture inverse liée à l'encaissement. */
    private void refundCollection(Transfer t, UUID actor, String reason) {
        if (t.getSourceType() != TransferSource.CASH_DEPOSIT) return;
        cash.reverseIfPresent("TRANSFER", t.getId(), CashEntryType.TRANSFER_COLLECTION,
                CashEntryType.TRANSFER_REFUND, reason, actor);
    }

    // ---------- lecture ----------

    @Transactional(readOnly = true)
    public TransferDto get(AuthUser me, UUID id) {
        return toDto(load(me, id, false));
    }

    @Transactional(readOnly = true)
    public PageDto<TransferSummary> list(AuthUser me, int page, int size) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        int p = Math.max(page, 0), s = Math.min(Math.max(size, 1), 100);
        if (allowed.isEmpty()) return PageDto.empty(p, s);
        Page<Transfer> res = transfers.findByCompanyIdAndOriginBranchIdIn(companyId, allowed,
                PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageDto.of(res, TransferSummary::from);
    }

    // ---------- interne ----------

    private Transfer build(AuthUser me, UUID companyId, TransferSource source, UUID lineId, Customer customer,
                           UUID beneficiaryId, Branch origin, Branch dest, String originCurrency,
                           BigDecimal principal, CommissionPolicy policy, String requestedDestCurrency, String key) {
        String destCurrency = requestedDestCurrency != null ? requestedDestCurrency : dest.getBaseCurrency();
        try {
            CurrencyRules.require(destCurrency);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }

        MarketRate rate = null;
        if (!destCurrency.equals(originCurrency)) {
            rate = fx.usablePair(companyId, originCurrency, destCurrency)
                    .orElseThrow(() -> unprocessable(
                            "Aucun taux de change approuvé et valide " + originCurrency + " → " + destCurrency));
        }

        TransferCalculator.Result c;
        try {
            c = TransferCalculator.compute(new TransferCalculator.Input(principal, originCurrency,
                    policy == null ? null : policy.getRatePercent(), policy == null ? null : policy.getMode(),
                    destCurrency, rate == null ? null : rate.getValue()));
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }

        // nombre de validations exigées : figé à la création
        int required = thresholds.findByCompanyIdAndCurrency(companyId, originCurrency)
                .map(th -> principal.compareTo(th.getDualApprovalFrom()) >= 0 ? 2 : 1).orElse(1);

        Transfer t = new Transfer();
        t.setCompanyId(companyId);
        t.setReference(numbers.next(companyId, "TRF"));
        t.setSourceType(source);
        t.setSettlementLineId(lineId);
        t.setCustomerId(customer.getId());
        t.setBeneficiaryId(beneficiaryId);
        t.setOriginBranchId(origin.getId());
        t.setDestinationBranchId(dest.getId());
        t.setOriginCurrency(originCurrency);
        t.setPrincipalAmount(c.principal());
        t.setFeePercent(policy == null ? null : policy.getRatePercent());
        t.setFeeMode(policy == null ? null : policy.getMode());
        t.setFeeAmount(c.fee());
        t.setNetAmount(c.net());
        t.setTotalCollected(c.totalCollected());
        t.setDestinationCurrency(destCurrency);
        t.setFxRateId(rate == null ? null : rate.getId());
        t.setFxRate(rate == null ? null : rate.getValue());
        t.setDestinationAmount(c.destinationAmount());
        t.setStatus(TransferStatus.PENDING_APPROVAL);
        t.setRequiredApprovals(required);
        t.setIdempotencyKey(key);
        t.setCreatedBy(me.userId());
        t = transfers.saveAndFlush(t);
        if (source == TransferSource.CASH_DEPOSIT) {                // le client remet les espèces : entrée de caisse
            cash.in(companyId, origin.getId(), originCurrency, c.totalCollected(), CashEntryType.TRANSFER_COLLECTION,
                    "TRANSFER", t.getId(), "Espèces encaissées pour " + t.getReference(), me.userId());
        }

        event(t, me.userId(), "CREATED", null, TransferStatus.PENDING_APPROVAL, null);
        audit.record(companyId, me.userId(), "TRANSFER_CREATED", "TRANSFER", t.getId(),
                Map.of("reference", t.getReference(), "source", source.name(), "requiredApprovals", required));
        return t;
    }

    private Transfer load(AuthUser me, UUID id, boolean forUpdate) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        Optional<Transfer> found = forUpdate
                ? transfers.findForUpdate(id, companyId)
                : transfers.findByIdAndCompanyId(id, companyId);
        return found.filter(t -> allowed.contains(t.getOriginBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Branch destination(UUID companyId, UUID destinationId, Branch origin) {
        Branch dest = branches.findByIdAndCompanyId(destinationId, companyId)
                .filter(b -> "ACTIVE".equals(b.getStatus()))
                .orElseThrow(() -> bad("Bureau destinataire inconnu"));
        if (dest.getId().equals(origin.getId())) {
            throw bad("Le bureau destinataire doit être différent du bureau d'origine");
        }
        return dest;
    }

    /** Un transfert rejeté ou annulé rend sa ligne d'achat disponible pour un nouveau transfert. */
    private void releaseLine(Transfer t) {
        if (t.getSettlementLineId() == null) return;
        lines.findById(t.getSettlementLineId()).ifPresent(l -> {
            if (l.getStatus() == LineStatus.TRANSFER_CREATED) l.setStatus(LineStatus.AWAITING_TRANSFER);
        });
    }

    private void requireVerified(Customer customer) {
        if (customer.getKycStatus() != KycStatus.VERIFIED) throw unprocessable("KYC du client non vérifié");
    }

    private void event(Transfer t, UUID actor, String type, TransferStatus from, TransferStatus to, String reason) {
        TransferEvent e = new TransferEvent();
        e.setCompanyId(t.getCompanyId());
        e.setTransferId(t.getId());
        e.setEventType(type);
        e.setActorId(actor);
        e.setFromStatus(from);
        e.setToStatus(to);
        e.setReason(reason);
        events.save(e);
    }

    private TransferDto toDto(Transfer t) {
        return TransferDto.from(t,
                approvals.findByTransferIdAndCompanyIdOrderByDecidedAtAsc(t.getId(), t.getCompanyId()),
                events.findByTransferIdAndCompanyIdOrderByCreatedAtAsc(t.getId(), t.getCompanyId()));
    }

    private static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private static ResponseStatusException conflict(String m) { return new ResponseStatusException(HttpStatus.CONFLICT, m); }
    private static ResponseStatusException unprocessable(String m) { return new ResponseStatusException(HttpStatus.valueOf(422), m); }

    // ---------- accès pour les autres modules (documents) ----------

    @Transactional(readOnly = true)
    public UUID visibleDestinationBranch(AuthUser me, UUID transferId) {
        return visible(me, transferId).getDestinationBranchId();
    }

    /** Dépôt d'une preuve : réservé au bureau destinataire, quand le transfert est prêt à être remis. */
    @Transactional(readOnly = true)
    public void requireDestinationAccess(AuthUser me, UUID transferId) {
        Transfer t = visible(me, transferId);
        if (!access.accessibleBranchIds(me).contains(t.getDestinationBranchId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (t.getStatus() != TransferStatus.READY_TO_PAY && t.getStatus() != TransferStatus.PARTIALLY_PAID) {
            throw conflict("La preuve de remise se dépose quand le transfert est prêt à être remis");
        }
    }

    @Transactional(readOnly = true)
    public boolean isVisible(AuthUser me, UUID transferId) {
        try {
            visible(me, transferId);
            return true;
        } catch (ResponseStatusException e) {
            return false;
        }
    }

    private Transfer visible(AuthUser me, UUID id) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        return transfers.findByIdAndCompanyId(id, companyId)
                .filter(t -> allowed.contains(t.getOriginBranchId())
                        || (allowed.contains(t.getDestinationBranchId())
                        && TransferRules.DESTINATION_VISIBLE.contains(t.getStatus())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}