package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.customer.Beneficiary;
import com.goldsaas.gold_saas.customer.BeneficiaryRepository;
import com.goldsaas.gold_saas.customer.Customer;
import com.goldsaas.gold_saas.customer.CustomerRepository;
import com.goldsaas.gold_saas.document.Document;
import com.goldsaas.gold_saas.document.DocumentOwnerType;
import com.goldsaas.gold_saas.document.DocumentRepository;
import com.goldsaas.gold_saas.ledger.CashEntryType;
import com.goldsaas.gold_saas.ledger.CashLedgerService;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import com.goldsaas.gold_saas.purchase.GoldPurchaseRepository;
import com.goldsaas.gold_saas.purchase.LineStatus;
import com.goldsaas.gold_saas.purchase.PurchaseStatus;
import com.goldsaas.gold_saas.purchase.SettlementLineRepository;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.transfer.FulfilmentDtos.*;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransferFulfilmentService {
    private static final int MAX_VERIFICATION_ATTEMPTS = 3;

    private final TransferRepository transfers;
    private final TransferApprovalRepository approvals;
    private final TransferEventRepository events;
    private final TransferPayoutRepository payouts;
    private final CustomerRepository customers;
    private final BeneficiaryRepository beneficiaries;
    private final DocumentRepository documents;
    private final SettlementLineRepository lines;
    private final GoldPurchaseRepository purchases;
    private final AccessService access;
    private final AuditService audit;
    private final CashLedgerService cash;

    // ---------- file de travail du bureau destinataire ----------

    @Transactional(readOnly = true)
    public PageDto<IncomingSummary> incoming(AuthUser me, int page, int size) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        int p = Math.max(page, 0), s = Math.min(Math.max(size, 1), 100);
        if (allowed.isEmpty()) return PageDto.empty(p, s);
        Page<Transfer> res = transfers.findByCompanyIdAndDestinationBranchIdInAndStatusIn(companyId, allowed,
                TransferRules.DESTINATION_VISIBLE, PageRequest.of(p, s, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageDto.of(res, IncomingSummary::from);
    }

    @Transactional(readOnly = true)
    public DestinationTransferDto view(AuthUser me, UUID id) {
        return toView(loadDestination(me, id, false));
    }

    // ---------- réception et contrôle ----------

    @Transactional
    public DestinationTransferDto receive(AuthUser me, UUID id) {
        Transfer t = loadDestination(me, id, true);
        if (t.getStatus() != TransferStatus.TRANSMITTED) {
            throw conflict("Ce transfert a déjà été reçu ou n'est pas disponible");
        }
        t.setStatus(TransferStatus.IN_CONTROL);
        transfers.saveAndFlush(t);
        event(t, me.userId(), "RECEIVED", TransferStatus.TRANSMITTED, TransferStatus.IN_CONTROL, null);
        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_RECEIVED", "TRANSFER", t.getId(), Map.of());
        return toView(t);
    }

    /**
     * Compare la pièce présentée à celle enregistrée, sans jamais la divulguer.
     * noRollbackFor : le compteur d'échecs doit être conservé même quand la réponse est une erreur.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public DestinationTransferDto verifyBeneficiary(AuthUser me, UUID id, VerifyRequest r) {
        Transfer t = loadDestination(me, id, true);
        if (t.getStatus() != TransferStatus.IN_CONTROL) throw conflict("Le transfert doit être en cours de contrôle");

        Beneficiary b = beneficiaries.findByIdAndCompanyId(t.getBeneficiaryId(), t.getCompanyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (b.getIdDocumentType() == null || b.getIdDocumentNumber() == null) {
            throw unprocessable("Aucune pièce d'identité enregistrée pour ce bénéficiaire : contactez le bureau d'origine");
        }
        boolean match = normalize(b.getIdDocumentType()).equals(normalize(r.idDocumentType()))
                && normalize(b.getIdDocumentNumber()).equals(normalize(r.idDocumentNumber()));

        if (match) {
            t.setBeneficiaryVerifiedAt(Instant.now());
            t.setBeneficiaryVerifiedBy(me.userId());
            t.setStatus(TransferStatus.READY_TO_PAY);
            transfers.saveAndFlush(t);
            event(t, me.userId(), "BENEFICIARY_VERIFIED", TransferStatus.IN_CONTROL, TransferStatus.READY_TO_PAY, null);
            audit.record(t.getCompanyId(), me.userId(), "TRANSFER_BENEFICIARY_VERIFIED", "TRANSFER", t.getId(), Map.of());
            return toView(t);
        }

        t.setFailedVerifications(t.getFailedVerifications() + 1);
        int left = MAX_VERIFICATION_ATTEMPTS - t.getFailedVerifications();
        event(t, me.userId(), "VERIFICATION_FAILED", t.getStatus(), t.getStatus(), null);   // jamais la pièce saisie
        String message;
        if (left <= 0) {
            t.setBlockedFrom(TransferStatus.IN_CONTROL);
            t.setStatus(TransferStatus.BLOCKED_COMPLIANCE);
            event(t, me.userId(), "HELD_AUTO", TransferStatus.IN_CONTROL, TransferStatus.BLOCKED_COMPLIANCE,
                    "Trop de pièces non conformes");
            message = "Pièce non conforme : transfert bloqué pour contrôle de conformité";
        } else {
            message = "Pièce non conforme : " + left + " tentative(s) restante(s)";
        }
        transfers.saveAndFlush(t);
        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_VERIFICATION_FAILED", "TRANSFER", t.getId(),
                Map.of("failedAttempts", t.getFailedVerifications()));
        throw unprocessable(message);
    }

    // ---------- remise ----------

    @Transactional
    public DestinationTransferDto payout(AuthUser me, UUID id, String key, PayoutRequest r) {
        Transfer t = loadDestination(me, id, true);                              // tenant + bureau destinataire + verrou
        if (key != null && payouts.findByTransferIdAndIdempotencyKey(t.getId(), key).isPresent()) {
            return toView(t);                                                    // requête rejouée : pas de double remise
        }
        if (t.getStatus() != TransferStatus.READY_TO_PAY && t.getStatus() != TransferStatus.PARTIALLY_PAID) {
            throw conflict("Le transfert n'est pas prêt à être remis");
        }
        if (t.getCreatedBy().equals(me.userId()) || approvals.existsByTransferIdAndApproverId(t.getId(), me.userId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "La création, la validation et la remise doivent être faites par des personnes distinctes");
        }
        String ccy = t.getDestinationCurrency();
        int scale = CurrencyRules.scale(ccy);
        if (r.amount().scale() > scale) throw bad("Montant invalide : " + scale + " décimale(s) maximum en " + ccy);

        BigDecimal paid = payouts.findByTransferIdAndCompanyIdOrderByPaidAtAsc(t.getId(), t.getCompanyId())
                .stream().map(TransferPayout::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = t.getDestinationAmount().subtract(paid);
        if (r.amount().compareTo(remaining) > 0) {
            throw conflict("Montant supérieur au solde restant (" + plain(remaining, ccy) + " " + ccy + ")");
        }
        documents.findByIdAndCompanyId(r.proofDocumentId(), t.getCompanyId())
                .filter(d -> d.getOwnerType() == DocumentOwnerType.TRANSFER && d.getOwnerId().equals(t.getId()))
                .orElseThrow(() -> bad("Preuve de remise introuvable pour ce transfert"));

        BigDecimal amount = r.amount().setScale(scale, RoundingMode.UNNECESSARY);
        TransferPayout p = new TransferPayout();
        p.setCompanyId(t.getCompanyId());
        p.setTransferId(t.getId());
        p.setAmount(amount);
        p.setCurrency(ccy);
        p.setProofDocumentId(r.proofDocumentId());
        p.setReference(r.reference());
        p.setIdempotencyKey(key);
        p.setPaidBy(me.userId());
        payouts.saveAndFlush(p);
        cash.out(t.getCompanyId(), t.getDestinationBranchId(), ccy, amount, CashEntryType.TRANSFER_PAYOUT,
                "TRANSFER_PAYOUT", p.getId(), "Remise bénéficiaire " + t.getReference(), me.userId());// une preuve ne sert qu'une fois (index unique)

        TransferStatus from = t.getStatus();
        event(t, me.userId(), "PAYOUT", from, from, plain(amount, ccy) + " " + ccy);
        if (remaining.subtract(amount).signum() == 0) {
            complete(t, me.userId(), from);
        } else {
            t.setStatus(TransferStatus.PARTIALLY_PAID);
        }
        transfers.saveAndFlush(t);

        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_PAYOUT", "TRANSFER", t.getId(),
                Map.of("amount", plain(amount, ccy), "currency", ccy, "status", t.getStatus().name()));
        return toView(t);
    }

    // ---------- conformité ----------

    @Transactional
    public TransferStatusDto hold(AuthUser me, UUID id, String reason) {
        Transfer t = loadEitherSide(me, id);
        if (!TransferRules.HOLDABLE.contains(t.getStatus())) {
            throw conflict("Ce transfert ne peut pas être bloqué dans son état actuel");
        }
        TransferStatus from = t.getStatus();
        t.setBlockedFrom(from);
        t.setStatus(TransferStatus.BLOCKED_COMPLIANCE);
        transfers.saveAndFlush(t);
        event(t, me.userId(), "HELD", from, TransferStatus.BLOCKED_COMPLIANCE, reason.trim());
        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_HELD", "TRANSFER", t.getId(), Map.of());
        return TransferStatusDto.of(t);
    }

    @Transactional
    public TransferStatusDto release(AuthUser me, UUID id, String reason) {
        Transfer t = loadEitherSide(me, id);
        if (t.getStatus() != TransferStatus.BLOCKED_COMPLIANCE) throw conflict("Ce transfert n'est pas bloqué");
        TransferStatus to = t.getBlockedFrom() == null ? TransferStatus.TRANSMITTED : t.getBlockedFrom();
        t.setStatus(to);
        t.setBlockedFrom(null);
        t.setFailedVerifications(0);                                             // nouvelle série de tentatives
        transfers.saveAndFlush(t);
        event(t, me.userId(), "RELEASED", TransferStatus.BLOCKED_COMPLIANCE, to, reason.trim());
        audit.record(t.getCompanyId(), me.userId(), "TRANSFER_RELEASED", "TRANSFER", t.getId(), Map.of());
        return TransferStatusDto.of(t);
    }

    // ---------- interne ----------

    private void complete(Transfer t, UUID actor, TransferStatus from) {
        t.setStatus(TransferStatus.COMPLETED);
        t.setCompletedAt(Instant.now());
        event(t, actor, "COMPLETED", from, TransferStatus.COMPLETED, null);
        if (t.getSettlementLineId() == null) return;

        // transfert issu d'un achat d'or : la ligne est réglée, et le dossier peut être clos
        lines.findById(t.getSettlementLineId()).ifPresent(l -> {
            l.setStatus(LineStatus.TRANSFERRED);
            lines.saveAndFlush(l);
            purchases.findForUpdate(l.getPurchaseId(), t.getCompanyId()).ifPresent(p -> {
                if (p.getStatus() != PurchaseStatus.SETTLING) return;
                boolean allDone = lines.findByPurchaseIdAndCompanyIdOrderByCreatedAtAsc(p.getId(), p.getCompanyId())
                        .stream().filter(x -> x.getStatus() != LineStatus.CANCELLED)
                        .allMatch(x -> x.getStatus() == LineStatus.PAID || x.getStatus() == LineStatus.TRANSFERRED);
                if (allDone) {
                    p.setStatus(PurchaseStatus.COMPLETED);
                    purchases.saveAndFlush(p);
                }
            });
        });
    }

    private Transfer loadDestination(AuthUser me, UUID id, boolean lock) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        Optional<Transfer> found = lock ? transfers.findForUpdate(id, companyId) : transfers.findByIdAndCompanyId(id, companyId);
        return found.filter(t -> allowed.contains(t.getDestinationBranchId())
                        && TransferRules.DESTINATION_VISIBLE.contains(t.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Transfer loadEitherSide(AuthUser me, UUID id) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        return transfers.findForUpdate(id, companyId)
                .filter(t -> allowed.contains(t.getOriginBranchId())
                        || (allowed.contains(t.getDestinationBranchId())
                        && TransferRules.DESTINATION_VISIBLE.contains(t.getStatus())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private DestinationTransferDto toView(Transfer t) {
        Customer c = customers.findByIdAndCompanyId(t.getCustomerId(), t.getCompanyId()).orElseThrow();
        Beneficiary b = beneficiaries.findByIdAndCompanyId(t.getBeneficiaryId(), t.getCompanyId()).orElseThrow();
        List<TransferPayout> ps = payouts.findByTransferIdAndCompanyIdOrderByPaidAtAsc(t.getId(), t.getCompanyId());
        return DestinationTransferDto.of(t, c, b, ps);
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

    private static String normalize(String s) {
        return s.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
    }

    private static String plain(BigDecimal v, String currency) {
        return v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP).toPlainString();
    }

    private static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private static ResponseStatusException conflict(String m) { return new ResponseStatusException(HttpStatus.CONFLICT, m); }
    private static ResponseStatusException unprocessable(String m) { return new ResponseStatusException(HttpStatus.valueOf(422), m); }
}