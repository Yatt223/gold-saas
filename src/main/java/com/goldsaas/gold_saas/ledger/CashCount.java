// CashCount.java
package com.goldsaas.gold_saas.ledger;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "cash_counts")
@Getter @Setter @NoArgsConstructor
public class CashCount {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "branch_id", nullable = false, updatable = false) private UUID branchId;
    @Column(nullable = false, updatable = false) private String currency;
    @Column(name = "expected_amount", nullable = false, updatable = false) private BigDecimal expectedAmount;
    @Column(name = "counted_amount", nullable = false, updatable = false) private BigDecimal countedAmount;
    @Column(nullable = false, updatable = false) private BigDecimal variance;
    @Column(updatable = false) private String note;
    @Column(name = "counted_by", nullable = false, updatable = false) private UUID countedBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
}