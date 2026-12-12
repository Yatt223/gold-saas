// TransferEventRepository.java
package com.goldsaas.gold_saas.transfer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TransferEventRepository extends JpaRepository<TransferEvent, UUID> {
    List<TransferEvent> findByTransferIdAndCompanyIdOrderByCreatedAtAsc(UUID transferId, UUID companyId);
}