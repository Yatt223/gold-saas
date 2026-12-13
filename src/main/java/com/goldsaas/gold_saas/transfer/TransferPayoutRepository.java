package com.goldsaas.gold_saas.transfer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferPayoutRepository extends JpaRepository<TransferPayout, UUID> {
    List<TransferPayout> findByTransferIdAndCompanyIdOrderByPaidAtAsc(UUID transferId, UUID companyId);
    Optional<TransferPayout> findByTransferIdAndIdempotencyKey(UUID transferId, String key);
}