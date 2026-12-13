package com.goldsaas.gold_saas.transfer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfer_payouts")
@Getter @Setter @NoArgsConstructor
public class TransferPayout {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "transfer_id", nullable = false, updatable = false) private UUID transferId;
    @Column(nullable = false, updatable = false) private BigDecimal amount;
    @Column(nullable = false, updatable = false) private String currency;
    @Column(name = "proof_document_id", nullable = false, updatable = false) private UUID proofDocumentId;
    @Column(updatable = false) private String reference;
    @Column(name = "idempotency_key", updatable = false) private String idempotencyKey;
    @Column(name = "paid_by", nullable = false, updatable = false) private UUID paidBy;
    @Column(name = "paid_at", nullable = false, updatable = false) private Instant paidAt = Instant.now();
}