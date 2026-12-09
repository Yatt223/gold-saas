package com.goldsaas.gold_saas.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Optional<Customer> findByIdAndCompanyId(UUID id, UUID companyId);

    Page<Customer> findByCompanyIdAndBranchIdIn(UUID companyId, Collection<UUID> branchIds, Pageable pageable);

    @Query("""
            select c from Customer c
            where c.companyId = :companyId and c.branchId in :branchIds
              and (lower(c.lastName) like lower(concat('%', :q, '%'))
                or lower(c.firstName) like lower(concat('%', :q, '%'))
                or c.customerNumber like concat('%', :q, '%'))
            """)
    Page<Customer> search(@Param("companyId") UUID companyId,
                          @Param("branchIds") Collection<UUID> branchIds,
                          @Param("q") String q, Pageable pageable);
}