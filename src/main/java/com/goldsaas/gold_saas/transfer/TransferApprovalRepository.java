// TransferApprovalRepository.java
package com.goldsaas.gold_saas.transfer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TransferApprovalRepository extends JpaRepository<TransferApproval, UUID> {
    List<TransferApproval> findByTransferIdAndCompanyIdOrderByDecidedAtAsc(UUID transferId, UUID companyId);
    boolean existsByTransferIdAndApproverId(UUID transferId, UUID approverId);
    long countByTransferIdAndDecision(UUID transferId, ApprovalDecision decision);
}