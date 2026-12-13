// TransferRepository.java
package com.goldsaas.gold_saas.transfer;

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

public interface TransferRepository extends JpaRepository<Transfer, UUID> {
    Optional<Transfer> findByIdAndCompanyId(UUID id, UUID companyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transfer t where t.id = :id and t.companyId = :companyId")
    Optional<Transfer> findForUpdate(@Param("id") UUID id, @Param("companyId") UUID companyId);

    Page<Transfer> findByCompanyIdAndOriginBranchIdIn(UUID companyId, Collection<UUID> branchIds, Pageable pageable);

    Optional<Transfer> findByCompanyIdAndCreatedByAndIdempotencyKey(UUID companyId, UUID createdBy, String key);

    Page<Transfer> findByCompanyIdAndDestinationBranchIdInAndStatusIn(
            UUID companyId, Collection<UUID> branchIds, Collection<TransferStatus> statuses, Pageable pageable);
}