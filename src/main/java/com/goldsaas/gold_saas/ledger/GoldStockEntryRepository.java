// GoldStockEntryRepository.java
package com.goldsaas.gold_saas.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GoldStockEntryRepository extends JpaRepository<GoldStockEntry, UUID> {

    Optional<GoldStockEntry> findBySourceTypeAndSourceIdAndEntryType(String sourceType, UUID sourceId, StockEntryType type);

    boolean existsByReversalOf(UUID entryId);

    Page<GoldStockEntry> findByCompanyIdAndBranchIdOrderByCreatedAtDesc(UUID companyId, UUID branchId, Pageable pageable);

    @Query("""
            select new com.goldsaas.gold_saas.ledger.StockBalance(e.branchId,
                   sum(case when e.direction = :in then e.weightGrams else -e.weightGrams end),
                   sum(case when e.direction = :in then e.fineGrams else -e.fineGrams end))
            from GoldStockEntry e
            where e.companyId = :companyId and e.branchId in :branchIds
            group by e.branchId
            order by e.branchId
            """)
    List<StockBalance> balances(@Param("companyId") UUID companyId, @Param("branchIds") Collection<UUID> branchIds,
                                @Param("in") LedgerDirection in);
}