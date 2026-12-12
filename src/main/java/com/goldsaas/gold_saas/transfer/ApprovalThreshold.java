package com.goldsaas.gold_saas.transfer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "approval_thresholds")
@Getter @Setter @NoArgsConstructor
public class ApprovalThreshold {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(nullable = false, updatable = false) private String currency;
    @Column(name = "dual_approval_from", nullable = false) private BigDecimal dualApprovalFrom;
    @Column(name = "updated_by", nullable = false) private UUID updatedBy;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    @Version
    private Long version;
}