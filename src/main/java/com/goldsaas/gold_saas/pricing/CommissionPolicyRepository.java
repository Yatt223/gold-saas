package com.goldsaas.gold_saas.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CommissionPolicyRepository extends JpaRepository<CommissionPolicy, UUID> {

    List<CommissionPolicy> findByCompanyIdOrderByValidFromDesc(UUID companyId);

    Optional<CommissionPolicy> findFirstByCompanyIdAndBranchIdAndServiceTypeAndValidFromLessThanEqualOrderByValidFromDesc(
            UUID companyId, UUID branchId, ServiceType serviceType, Instant now);

    Optional<CommissionPolicy> findFirstByCompanyIdAndBranchIdIsNullAndServiceTypeAndValidFromLessThanEqualOrderByValidFromDesc(
            UUID companyId, ServiceType serviceType, Instant now);
}