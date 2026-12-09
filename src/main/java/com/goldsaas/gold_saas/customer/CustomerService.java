package com.goldsaas.gold_saas.customer;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.common.NumberSequenceService;
import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerService {
    private final CustomerRepository customers;
    private final AccessService access;
    private final NumberSequenceService numbers;
    private final AuditService audit;

    @Transactional
    public CustomerDto create(AuthUser me, CustomerRequest r) {
        UUID companyId = access.requireCompany(me);
        access.requireBranchForWrite(me, r.branchId());

        Customer c = new Customer();
        c.setCompanyId(companyId);
        c.setBranchId(r.branchId());
        c.setCustomerNumber(numbers.next(companyId, "CUS"));
        c.setCreatedBy(me.userId());
        apply(c, r);
        c = customers.saveAndFlush(c);   // flush : la contrainte de doublon est vérifiée ici

        audit.record(companyId, me.userId(), "CUSTOMER_CREATED", "CUSTOMER", c.getId(),
                Map.of("branchId", c.getBranchId().toString(), "kycStatus", c.getKycStatus().name()));
        return CustomerDto.from(c);
    }

    @Transactional(readOnly = true)
    public PageDto<CustomerDto> list(AuthUser me, String q, int page, int size) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> branches = access.accessibleBranchIds(me);
        int p = Math.max(page, 0), s = Math.min(Math.max(size, 1), 100);
        if (branches.isEmpty()) return PageDto.empty(p, s);

        Pageable pageable = PageRequest.of(p, s, Sort.by("lastName", "firstName"));
        Page<Customer> res = (q == null || q.isBlank())
                ? customers.findByCompanyIdAndBranchIdIn(companyId, branches, pageable)
                : customers.search(companyId, branches, q.trim(), pageable);
        return PageDto.of(res, CustomerDto::from);
    }

    @Transactional(readOnly = true)
    public CustomerDto get(AuthUser me, UUID id) {
        return CustomerDto.from(getAccessible(me, id));
    }

    /** Point d'entrée unique pour charger un client : tenant ET agence vérifiés. */
    @Transactional(readOnly = true)
    public Customer getAccessible(AuthUser me, UUID id) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> branches = access.accessibleBranchIds(me);
        return customers.findByIdAndCompanyId(id, companyId)
                .filter(c -> branches.contains(c.getBranchId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional
    public CustomerDto update(AuthUser me, UUID id, CustomerRequest r) {
        Customer c = getAccessible(me, id);
        if (r.version() == null || !r.version().equals(c.getVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Fiche modifiée entre-temps. Rechargez-la.");
        }
        boolean identityChanged = !Objects.equals(c.getFirstName(), r.firstName())
                || !Objects.equals(c.getLastName(), r.lastName())
                || !Objects.equals(c.getDateOfBirth(), r.dateOfBirth())
                || !Objects.equals(c.getIdDocumentType(), r.idDocumentType())
                || !Objects.equals(c.getIdDocumentNumber(), r.idDocumentNumber());

        apply(c, r);
        boolean kycReset = identityChanged && c.getKycStatus() == KycStatus.VERIFIED;
        if (kycReset) c.setKycStatus(KycStatus.PENDING);   // identité modifiée : nouvelle vérification requise
        c = customers.saveAndFlush(c);

        audit.record(c.getCompanyId(), me.userId(), "CUSTOMER_UPDATED", "CUSTOMER", c.getId(),
                Map.of("identityChanged", identityChanged, "kycReset", kycReset));
        return CustomerDto.from(c);
    }

    @Transactional
    public CustomerDto reviewKyc(AuthUser me, UUID id, KycDecisionRequest r) {
        Customer c = getAccessible(me, id);
        if (r.status() == KycStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Statut invalide");
        }
        if (r.status() == KycStatus.REJECTED && (r.reason() == null || r.reason().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Motif obligatoire pour un rejet");
        }
        if (c.getCreatedBy().equals(me.userId())) {   // séparation des tâches
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez pas valider votre propre dossier");
        }
        c.setKycStatus(r.status());
        c = customers.saveAndFlush(c);

        audit.record(c.getCompanyId(), me.userId(), "CUSTOMER_KYC_" + r.status().name(), "CUSTOMER", c.getId(),
                Map.of("status", r.status().name(), "hasReason", r.reason() != null));
        return CustomerDto.from(c);
    }

    private void apply(Customer c, CustomerRequest r) {
        c.setFirstName(r.firstName().trim());
        c.setLastName(r.lastName().trim());
        c.setDateOfBirth(r.dateOfBirth());
        c.setNationality(r.nationality());
        c.setPhone(r.phone());
        c.setEmail(r.email());
        c.setAddress(r.address());
        c.setIdDocumentType(r.idDocumentType());
        c.setIdDocumentNumber(r.idDocumentNumber());
    }
}