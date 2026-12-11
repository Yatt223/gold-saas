package com.goldsaas.gold_saas.purchase;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SettlementLineRepository extends JpaRepository<SettlementLine, UUID> {
    List<SettlementLine> findByPurchaseIdAndCompanyIdOrderByCreatedAtAsc(UUID purchaseId, UUID companyId);
    Optional<SettlementLine> findByIdAndPurchaseIdAndCompanyId(UUID id, UUID purchaseId, UUID companyId);
}