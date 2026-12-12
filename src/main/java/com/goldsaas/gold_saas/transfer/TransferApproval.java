package com.goldsaas.gold_saas.transfer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfer_approvals")
@Getter @Setter @NoArgsConstructor
public class TransferApproval {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "transfer_id", nullable = false, updatable = false) private UUID transferId;
    @Column(name = "approver_id", nullable = false, updatable = false) private UUID approverId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false) private ApprovalDecision decision;

    @Column(updatable = false) private String reason;
    @Column(name = "decided_at", nullable = false, updatable = false) private Instant decidedAt = Instant.now();
}