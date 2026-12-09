package com.goldsaas.gold_saas.customer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BeneficiaryRepository extends JpaRepository<Beneficiary, UUID> {
    List<Beneficiary> findByCompanyIdAndCustomerIdOrderByFullName(UUID companyId, UUID customerId);
    Optional<Beneficiary> findByIdAndCompanyId(UUID id, UUID companyId);
}