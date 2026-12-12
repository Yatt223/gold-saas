// ApprovalThresholdRepository.java
package com.goldsaas.gold_saas.transfer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApprovalThresholdRepository extends JpaRepository<ApprovalThreshold, UUID> {
    Optional<ApprovalThreshold> findByCompanyIdAndCurrency(UUID companyId, String currency);
    List<ApprovalThreshold> findByCompanyIdOrderByCurrency(UUID companyId);
}