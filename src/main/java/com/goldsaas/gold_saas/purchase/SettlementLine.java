package com.goldsaas.gold_saas.purchase;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "settlement_lines")
@Getter @Setter @NoArgsConstructor
public class SettlementLine {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "purchase_id", nullable = false, updatable = false) private UUID purchaseId;
    @Column(name = "quote_id", nullable = false, updatable = false) private UUID quoteId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false) private SettlementKind kind;

    @Column(nullable = false, updatable = false) private BigDecimal amount;
    @Column(nullable = false, updatable = false) private String currency;
    @Column(name = "beneficiary_id", updatable = false) private UUID beneficiaryId;
    @Column(name = "destination_branch_id", updatable = false) private UUID destinationBranchId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false) private LineStatus status;

    @Column(name = "paid_by") private UUID paidBy;
    @Column(name = "paid_at") private Instant paidAt;
    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    @Version
    private Long version;
}