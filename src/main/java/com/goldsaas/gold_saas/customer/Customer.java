package com.goldsaas.gold_saas.customer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "customers")
@Getter @Setter @NoArgsConstructor
public class Customer {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;
    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;
    @Column(name = "customer_number", nullable = false, updatable = false)
    private String customerNumber;

    @Column(name = "first_name", nullable = false) private String firstName;
    @Column(name = "last_name", nullable = false) private String lastName;
    @Column(name = "date_of_birth") private LocalDate dateOfBirth;
    private String nationality;
    private String phone;
    private String email;
    private String address;
    @Column(name = "id_document_type") private String idDocumentType;
    @Column(name = "id_document_number") private String idDocumentNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "kyc_status", nullable = false)
    private KycStatus kycStatus = KycStatus.PENDING;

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