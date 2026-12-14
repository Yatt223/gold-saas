// CashEntryRepository.java
package com.goldsaas.gold_saas.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CashEntryRepository extends JpaRepository<CashEntry, UUID> {

    Optional<CashEntry> findBySourceTypeAndSourceIdAndEntryType(String sourceType, UUID sourceId, CashEntryType type);

    boolean existsByReversalOf(UUID entryId);

    Page<CashEntry> findByCompanyIdAndBranchIdAndCurrencyOrderByCreatedAtDesc(
            UUID companyId, UUID branchId, String currency, Pageable pageable);

    /** Solde d'une caisse (null s'il n'y a encore aucune écriture). */
    @Query("""
            select sum(case when e.direction = :in then e.amount else -e.amount end)
            from CashEntry e
            where e.companyId = :companyId and e.branchId = :branchId and e.currency = :currency
            """)
    BigDecimal balance(@Param("companyId") UUID companyId, @Param("branchId") UUID branchId,
                       @Param("currency") String currency, @Param("in") LedgerDirection in);

    @Query("""
            select new com.goldsaas.gold_saas.ledger.CashBalance(e.branchId, e.currency,
                   sum(case when e.direction = :in then e.amount else -e.amount end))
            from CashEntry e
            where e.companyId = :companyId and e.branchId in :branchIds
            group by e.branchId, e.currency
            order by e.branchId, e.currency
            """)
    List<CashBalance> balances(@Param("companyId") UUID companyId, @Param("branchIds") Collection<UUID> branchIds,
                               @Param("in") LedgerDirection in);
}