package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.pricing.CommissionMode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfers")
@Getter @Setter @NoArgsConstructor
public class Transfer {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(nullable = false, updatable = false) private String reference;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, updatable = false) private TransferSource sourceType;

    @Column(name = "settlement_line_id", updatable = false) private UUID settlementLineId;
    @Column(name = "customer_id", nullable = false, updatable = false) private UUID customerId;
    @Column(name = "beneficiary_id", nullable = false, updatable = false) private UUID beneficiaryId;
    @Column(name = "origin_branch_id", nullable = false, updatable = false) private UUID originBranchId;
    @Column(name = "destination_branch_id", nullable = false, updatable = false) private UUID destinationBranchId;

    @Column(name = "origin_currency", nullable = false, updatable = false) private String originCurrency;
    @Column(name = "principal_amount", nullable = false, updatable = false) private BigDecimal principalAmount;
    @Column(name = "fee_percent", updatable = false) private BigDecimal feePercent;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_mode", updatable = false) private CommissionMode feeMode;

    @Column(name = "fee_amount", nullable = false, updatable = false) private BigDecimal feeAmount;
    @Column(name = "net_amount", nullable = false, updatable = false) private BigDecimal netAmount;
    @Column(name = "total_collected", nullable = false, updatable = false) private BigDecimal totalCollected;

    @Column(name = "destination_currency", nullable = false, updatable = false) private String destinationCurrency;
    @Column(name = "fx_rate_id", updatable = false) private UUID fxRateId;
    @Column(name = "fx_rate", updatable = false) private BigDecimal fxRate;
    @Column(name = "destination_amount", nullable = false, updatable = false) private BigDecimal destinationAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false) private TransferStatus status;

    @Column(name = "required_approvals", nullable = false, updatable = false) private int requiredApprovals;
    @Column(name = "idempotency_key", updatable = false) private String idempotencyKey;
    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(name = "blocked_from") private TransferStatus blockedFrom;
    @Column(name = "beneficiary_verified_at") private Instant beneficiaryVerifiedAt;
    @Column(name = "beneficiary_verified_by") private UUID beneficiaryVerifiedBy;
    @Column(name = "failed_verifications", nullable = false) private int failedVerifications;
    @Column(name = "completed_at") private Instant completedAt;

    @Version
    private Long version;

    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }
}