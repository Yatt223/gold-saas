// GoldQuoteRepository.java
package com.goldsaas.gold_saas.purchase;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoldQuoteRepository extends JpaRepository<GoldQuote, UUID> {
    Optional<GoldQuote> findByPurchaseIdAndQuoteNo(UUID purchaseId, int quoteNo);
    List<GoldQuote> findByPurchaseIdAndCompanyIdOrderByQuoteNoAsc(UUID purchaseId, UUID companyId);
}