package com.goldsaas.gold_saas.customer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "beneficiaries")
@Getter @Setter @NoArgsConstructor
public class Beneficiary {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;
    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "full_name", nullable = false) private String fullName;
    private String phone;
    private String email;
    @Column(name = "country_code") private String countryCode;
    private String relationship;
    @Column(name = "id_document_type") private String idDocumentType;
    @Column(name = "id_document_number") private String idDocumentNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false)
    private KycStatus verificationStatus = KycStatus.PENDING;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private Long version;

    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }
}