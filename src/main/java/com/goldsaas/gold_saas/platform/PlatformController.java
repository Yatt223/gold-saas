package com.goldsaas.gold_saas.platform;

import com.goldsaas.gold_saas.identity.UserDtos;
import com.goldsaas.gold_saas.platform.PlatformDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/platform")
@RequiredArgsConstructor
public class PlatformController {
    private final PlatformService service;

    @PostMapping("/companies")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PLATFORM_COMPANY_MANAGE')")
    public CompanyDto createCompany(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CompanyRequest r) {
        return service.createCompany(me, r);
    }

    @GetMapping("/companies")
    @PreAuthorize("hasAuthority('PLATFORM_COMPANY_MANAGE')")
    public List<CompanyDto> listCompanies() {
        return service.listCompanies();
    }

    @PostMapping("/companies/{id}/status")
    @PreAuthorize("hasAuthority('PLATFORM_COMPANY_MANAGE')")
    public CompanyDto setStatus(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                @Valid @RequestBody CompanyStatusRequest r) {
        return service.setCompanyStatus(me, id, r.status());
    }

    @PostMapping("/companies/{id}/branches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PLATFORM_BRANCH_MANAGE')")
    public PlatformBranchDto createBranch(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                          @Valid @RequestBody BranchRequest r) {
        return service.createBranch(me, id, r);
    }

    @GetMapping("/companies/{id}/branches")
    @PreAuthorize("hasAuthority('PLATFORM_BRANCH_MANAGE')")
    public List<PlatformBranchDto> listBranches(@PathVariable UUID id) {
        return service.listBranches(id);
    }

    @PostMapping("/companies/{id}/owners")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PLATFORM_OWNER_CREATE')")
    public UserDtos.CreatedUser createOwner(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                            @Valid @RequestBody OwnerRequest r) {
        return service.createOwner(me, id, r);
    }

    @PostMapping("/companies/{id}/owners/{userId}/reset-password")
    @PreAuthorize("hasAuthority('PLATFORM_OWNER_CREATE')")
    public UserDtos.CreatedUser resetOwnerPassword(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                                   @PathVariable UUID userId) {
        return service.resetOwnerPassword(me, id, userId);
    }
}