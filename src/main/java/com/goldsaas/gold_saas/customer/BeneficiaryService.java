package com.goldsaas.gold_saas.customer;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BeneficiaryService {
    private final BeneficiaryRepository beneficiaries;
    private final CustomerService customerService;
    private final AuditService audit;

    @Transactional
    public BeneficiaryDto create(AuthUser me, UUID customerId, BeneficiaryRequest r) {
        Customer customer = customerService.getAccessible(me, customerId);   // tenant + agence
        Beneficiary b = new Beneficiary();
        b.setCompanyId(customer.getCompanyId());                              // jamais depuis la requête
        b.setCustomerId(customer.getId());
        b.setCreatedBy(me.userId());
        b.setFullName(r.fullName().trim());
        b.setPhone(r.phone());
        b.setEmail(r.email());
        b.setCountryCode(r.countryCode());
        b.setRelationship(r.relationship());
        b.setIdDocumentType(r.idDocumentType());
        b.setIdDocumentNumber(r.idDocumentNumber());
        b = beneficiaries.saveAndFlush(b);

        audit.record(b.getCompanyId(), me.userId(), "BENEFICIARY_CREATED", "BENEFICIARY", b.getId(),
                Map.of("customerId", customerId.toString()));
        return BeneficiaryDto.from(b);
    }

    @Transactional(readOnly = true)
    public List<BeneficiaryDto> list(AuthUser me, UUID customerId) {
        Customer customer = customerService.getAccessible(me, customerId);
        return beneficiaries.findByCompanyIdAndCustomerIdOrderByFullName(customer.getCompanyId(), customerId)
                .stream().map(BeneficiaryDto::from).toList();
    }

    @Transactional(readOnly = true)
    public Beneficiary getAccessible(AuthUser me, UUID customerId, UUID id) {
        Customer customer = customerService.getAccessible(me, customerId);
        return beneficiaries.findByIdAndCompanyId(id, customer.getCompanyId())
                .filter(b -> b.getCustomerId().equals(customerId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** Pour les documents : charge un bénéficiaire sans connaître son client. */
    @Transactional(readOnly = true)
    public Beneficiary getAccessible(AuthUser me, UUID id) {
        Beneficiary b = beneficiaries.findByIdAndCompanyId(id, me.companyId() == null ? new UUID(0, 0) : me.companyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        customerService.getAccessible(me, b.getCustomerId());   // 404 si l'agence n'est pas autorisée
        return b;
    }
}