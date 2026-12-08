package com.goldsaas.gold_saas.tenant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BranchRepository extends JpaRepository<Branch, UUID> {
    List<Branch> findByCompanyId(UUID companyId);
    Optional<Branch> findByIdAndCompanyId(UUID id, UUID companyId);
}