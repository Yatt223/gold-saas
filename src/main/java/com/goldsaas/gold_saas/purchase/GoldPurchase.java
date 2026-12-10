package com.goldsaas.gold_saas.purchase;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gold_purchases")
@Getter @Setter @NoArgsConstructor
public class GoldPurchase {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "branch_id", nullable = false, updatable = false) private UUID branchId;
    @Column(name = "customer_id", nullable = false, updatable = false) private UUID customerId;
    @Column(nullable = false, updatable = false) private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false) private PurchaseStatus status;

    @Column(name = "current_quote_no", nullable = false) private int currentQuoteNo;
    @Column(name = "idempotency_key", updatable = false) private String idempotencyKey;
    @Column(name = "cancel_reason") private String cancelReason;
    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    @Version
    private Long version;

    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }
}