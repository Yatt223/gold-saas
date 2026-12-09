package com.goldsaas.gold_saas.document;

import com.goldsaas.gold_saas.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {
    private final DocumentService service;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DOCUMENT_UPLOAD')")
    public DocumentDto upload(@AuthenticationPrincipal AuthUser me,
                              @RequestParam DocumentOwnerType ownerType,
                              @RequestParam UUID ownerId,
                              @RequestParam DocumentType documentType,
                              @RequestParam("file") MultipartFile file) {
        return service.upload(me, ownerType, ownerId, documentType, file);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('DOCUMENT_VIEW')")
    public List<DocumentDto> list(@AuthenticationPrincipal AuthUser me,
                                  @RequestParam DocumentOwnerType ownerType, @RequestParam UUID ownerId) {
        return service.list(me, ownerType, ownerId);
    }

    @GetMapping("/{id}/content")
    @PreAuthorize("hasAuthority('DOCUMENT_VIEW')")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        var c = service.download(me, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(c.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(c.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(c.data());
    }
}