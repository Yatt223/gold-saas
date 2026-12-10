package com.goldsaas.gold_saas.pricing;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.identity.User;
import com.goldsaas.gold_saas.pricing.PricingDtos.CommissionPolicyDto;
import com.goldsaas.gold_saas.pricing.PricingDtos.CommissionPolicyRequest;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CommissionPolicyService {
    private final CommissionPolicyRepository policies;
    private final AccessService access;
    private final AuditService audit;

    @Transactional
    public CommissionPolicyDto create(AuthUser me, CommissionPolicyRequest r) {
        UUID companyId = access.requireCompany(me);
        User actor = access.loadActiveUser(me, companyId);

        if (r.branchId() != null) {
            access.requireBranchForWrite(me, r.branchId());
        } else if (!access.isCompanyWide(actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Seul le propriétaire définit la politique de l'entreprise");
        }
        Instant now = Instant.now();
        Instant validFrom = r.validFrom() != null ? r.validFrom() : now;
        if (validFrom.isBefore(now.minusSeconds(60))) {          // jamais rétroactif
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Une politique ne peut pas être rétroactive");
        }
        CommissionPolicy p = new CommissionPolicy();
        p.setCompanyId(companyId);
        p.setBranchId(r.branchId());
        p.setServiceType(r.serviceType());
        p.setRatePercent(r.ratePercent());
        p.setMode(r.mode());
        p.setValidFrom(validFrom);
        p.setCreatedBy(me.userId());
        p = policies.saveAndFlush(p);

        audit.record(companyId, me.userId(), "COMMISSION_POLICY_CREATED", "COMMISSION_POLICY", p.getId(),
                Map.of("serviceType", p.getServiceType().name(), "branchScoped", p.getBranchId() != null));
        return CommissionPolicyDto.from(p);
    }

    @Transactional(readOnly = true)
    public List<CommissionPolicyDto> list(AuthUser me) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> mine = access.accessibleBranchIds(me);
        return policies.findByCompanyIdOrderByValidFromDesc(companyId).stream()
                .filter(p -> p.getBranchId() == null || mine.contains(p.getBranchId()))
                .map(CommissionPolicyDto::from).toList();
    }
}