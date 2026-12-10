package com.goldsaas.gold_saas.pricing;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "commission_policies")
@Getter @Setter @NoArgsConstructor
public class CommissionPolicy {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "branch_id", updatable = false) private UUID branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false, updatable = false) private ServiceType serviceType;

    @Column(name = "rate_percent", nullable = false, updatable = false, precision = 7, scale = 4)
    private BigDecimal ratePercent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false) private CommissionMode mode;

    @Column(name = "valid_from", nullable = false, updatable = false) private Instant validFrom;
    @Column(name = "created_by", nullable = false, updatable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
}