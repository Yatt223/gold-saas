package com.goldsaas.gold_saas.transfer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transfer_events")
@Getter @Setter @NoArgsConstructor
public class TransferEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "transfer_id", nullable = false, updatable = false) private UUID transferId;
    @Column(name = "event_type", nullable = false, updatable = false) private String eventType;
    @Column(name = "actor_id", nullable = false, updatable = false) private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", updatable = false) private TransferStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", updatable = false) private TransferStatus toStatus;

    @Column(updatable = false) private String reason;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
}