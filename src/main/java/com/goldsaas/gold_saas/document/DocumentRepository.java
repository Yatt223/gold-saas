package com.goldsaas.gold_saas.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {
    Optional<Document> findByIdAndCompanyId(UUID id, UUID companyId);
    List<Document> findByCompanyIdAndOwnerTypeAndOwnerIdOrderByUploadedAtDesc(
            UUID companyId, DocumentOwnerType ownerType, UUID ownerId);
}