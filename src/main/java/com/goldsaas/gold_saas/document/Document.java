package com.goldsaas.gold_saas.document;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "documents")
@Getter @Setter @NoArgsConstructor
public class Document {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false) private UUID companyId;
    @Column(name = "branch_id", nullable = false, updatable = false) private UUID branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "owner_type", nullable = false, updatable = false)
    private DocumentOwnerType ownerType;
    @Column(name = "owner_id", nullable = false, updatable = false) private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, updatable = false)
    private DocumentType documentType;

    @Column(name = "original_filename", nullable = false, updatable = false) private String originalFilename;
    @Column(name = "content_type", nullable = false, updatable = false) private String contentType;
    @Column(name = "size_bytes", nullable = false, updatable = false) private long sizeBytes;
    @Column(name = "storage_key", nullable = false, updatable = false) private String storageKey;
    @Column(name = "checksum_sha256", nullable = false, updatable = false) private String checksumSha256;
    @Column(name = "uploaded_by", nullable = false, updatable = false) private UUID uploadedBy;
    @Column(name = "uploaded_at", nullable = false, updatable = false) private Instant uploadedAt = Instant.now();
}