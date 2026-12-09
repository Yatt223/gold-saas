package com.goldsaas.gold_saas.document;

import java.time.Instant;
import java.util.UUID;

public record DocumentDto(UUID id, DocumentOwnerType ownerType, UUID ownerId, DocumentType documentType,
                          String originalFilename, String contentType, long sizeBytes,
                          String checksumSha256, Instant uploadedAt) {
    static DocumentDto from(Document d) {
        return new DocumentDto(d.getId(), d.getOwnerType(), d.getOwnerId(), d.getDocumentType(),
                d.getOriginalFilename(), d.getContentType(), d.getSizeBytes(),
                d.getChecksumSha256(), d.getUploadedAt());
    }
}