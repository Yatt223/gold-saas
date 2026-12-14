// GoldStockEntry.java
package com.goldsaas.gold_saas.ledger;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gold_stock_entries")
@Getter @Setter @NoArgsConstructor
public class GoldStockEntry {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "branch_id", nullable = false, updatable = false) private UUID branchId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false) private LedgerDirection direction;

    @Column(name = "weight_grams", nullable = false, updatable = false) private BigDecimal weightGrams;
    @Column(name = "fine_grams", nullable = false, updatable = false) private BigDecimal fineGrams;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false) private StockEntryType entryType;

    @Column(name = "source_type", updatable = false) private String sourceType;
    @Column(name = "source_id", updatable = false) private UUID sourceId;
    @Column(name = "reversal_of", updatable = false) private UUID reversalOf;
    @Column(updatable = false) private String reason;
    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
}