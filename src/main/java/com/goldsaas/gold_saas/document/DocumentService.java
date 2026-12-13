package com.goldsaas.gold_saas.document;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.customer.BeneficiaryService;
import com.goldsaas.gold_saas.customer.CustomerService;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.transfer.TransferService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentService {
    private static final long MAX_SIZE = 10L * 1024 * 1024;

    private final DocumentRepository documents;
    private final FileStorage storage;
    private final AccessService access;
    private final CustomerService customerService;
    private final BeneficiaryService beneficiaryService;
    private final AuditService audit;
    private final TransferService transferService;

    public record DocumentContent(String filename, String contentType, byte[] data) {}

    @Transactional
    public DocumentDto upload(AuthUser me, DocumentOwnerType ownerType, UUID ownerId,
                              DocumentType documentType, MultipartFile file) {
        UUID companyId = access.requireCompany(me);
        UUID branchId = resolveOwnerBranch(me, ownerType, ownerId);   // 404 si hors périmètre

        if (ownerType == DocumentOwnerType.TRANSFER) transferService.requireDestinationAccess(me, ownerId);

        if (file == null || file.isEmpty() || file.getSize() > MAX_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fichier vide ou trop volumineux");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fichier illisible");
        }
        String contentType = sniff(data);
        if (contentType == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type de fichier non autorisé (PDF, JPEG, PNG)");
        }

        Document d = new Document();
        d.setCompanyId(companyId);
        d.setBranchId(branchId);
        d.setOwnerType(ownerType);
        d.setOwnerId(ownerId);
        d.setDocumentType(documentType);
        d.setOriginalFilename(sanitize(file.getOriginalFilename()));
        d.setContentType(contentType);
        d.setSizeBytes(data.length);
        d.setStorageKey(companyId + "/" + UUID.randomUUID());
        d.setChecksumSha256(sha256(data));
        d.setUploadedBy(me.userId());
        d = documents.saveAndFlush(d);

        try {
            storage.store(d.getStorageKey(), data);   // si ça échoue, la transaction est annulée
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Stockage indisponible");
        }
        audit.record(companyId, me.userId(), "DOCUMENT_UPLOADED", "DOCUMENT", d.getId(),
                Map.of("ownerType", ownerType.name(), "documentType", documentType.name()));
        return DocumentDto.from(d);
    }

    @Transactional(readOnly = true)
    public List<DocumentDto> list(AuthUser me, DocumentOwnerType ownerType, UUID ownerId) {
        UUID companyId = access.requireCompany(me);
        resolveOwnerBranch(me, ownerType, ownerId);
        return documents.findByCompanyIdAndOwnerTypeAndOwnerIdOrderByUploadedAtDesc(companyId, ownerType, ownerId)
                .stream().map(DocumentDto::from).toList();
    }

    @Transactional
    public DocumentContent download(AuthUser me, UUID id) {
        UUID companyId = access.requireCompany(me);
        var branches = access.accessibleBranchIds(me);
        Document d = documents.findByIdAndCompanyId(id, companyId)
                .filter(x -> branches.contains(x.getBranchId())
                        || (x.getOwnerType() == DocumentOwnerType.TRANSFER
                        && transferService.isVisible(me, x.getOwnerId())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            byte[] data = storage.load(d.getStorageKey());
            audit.record(companyId, me.userId(), "DOCUMENT_DOWNLOADED", "DOCUMENT", d.getId(), Map.of());
            return new DocumentContent(d.getOriginalFilename(), d.getContentType(), data);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private UUID resolveOwnerBranch(AuthUser me, DocumentOwnerType type, UUID ownerId) {
        return switch (type) {
            case TRANSFER -> transferService.visibleDestinationBranch(me, ownerId);
            case CUSTOMER -> customerService.getAccessible(me, ownerId).getBranchId();
            case BENEFICIARY -> {
                var b = beneficiaryService.getAccessible(me, ownerId);
                yield customerService.getAccessible(me, b.getCustomerId()).getBranchId();

            }
        };
    }

    /** Type réel déduit des premiers octets : le Content-Type du client n'est pas fiable. */
    static String sniff(byte[] d) {
        if (d.length >= 5 && d[0] == '%' && d[1] == 'P' && d[2] == 'D' && d[3] == 'F' && d[4] == '-')
            return "application/pdf";
        if (d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF)
            return "image/jpeg";
        if (d.length >= 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G')
            return "image/png";
        return null;
    }

    private static String sanitize(String name) {
        if (name == null || name.isBlank()) return "document";
        String clean = name.replaceAll("[^A-Za-z0-9._ -]", "_");
        return clean.length() > 200 ? clean.substring(clean.length() - 200) : clean;
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}