// GoldPurchaseRepository.java
package com.goldsaas.gold_saas.purchase;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface GoldPurchaseRepository extends JpaRepository<GoldPurchase, UUID> {

    Optional<GoldPurchase> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Verrou d'écriture : sérialise les transitions d'état d'un même dossier. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from GoldPurchase p where p.id = :id and p.companyId = :companyId")
    Optional<GoldPurchase> findForUpdate(@Param("id") UUID id, @Param("companyId") UUID companyId);

    Page<GoldPurchase> findByCompanyIdAndBranchIdIn(UUID companyId, Collection<UUID> branchIds, Pageable pageable);

    Optional<GoldPurchase> findByCompanyIdAndCreatedByAndIdempotencyKey(UUID companyId, UUID createdBy, String key);
}