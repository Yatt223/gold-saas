package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.transfer.TransferDtos.ThresholdDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ApprovalThresholdService {
    private final ApprovalThresholdRepository repo;
    private final AccessService access;
    private final AuditService audit;

    @Transactional
    public ThresholdDto set(AuthUser me, String currency, BigDecimal amount) {
        UUID companyId = access.requireCompany(me);
        access.loadActiveUser(me, companyId);
        try {
            if (amount.scale() > CurrencyRules.scale(currency)) {
                throw new IllegalArgumentException("Montant invalide pour la devise " + currency);
            }
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        ApprovalThreshold th = repo.findByCompanyIdAndCurrency(companyId, currency).orElseGet(() -> {
            ApprovalThreshold n = new ApprovalThreshold();
            n.setCompanyId(companyId);
            n.setCurrency(currency);
            return n;
        });
        th.setDualApprovalFrom(amount);
        th.setUpdatedBy(me.userId());
        th.setUpdatedAt(Instant.now());
        th = repo.saveAndFlush(th);

        audit.record(companyId, me.userId(), "APPROVAL_THRESHOLD_SET", "APPROVAL_THRESHOLD", th.getId(),
                Map.of("currency", currency, "dualApprovalFrom", amount.toPlainString()));
        return ThresholdDto.from(th);
    }

    @Transactional(readOnly = true)
    public List<ThresholdDto> list(AuthUser me) {
        UUID companyId = access.requireCompany(me);
        access.loadActiveUser(me, companyId);
        return repo.findByCompanyIdOrderByCurrency(companyId).stream().map(ThresholdDto::from).toList();
    }
}