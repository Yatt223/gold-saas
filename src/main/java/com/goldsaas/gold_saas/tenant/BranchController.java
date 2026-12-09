package com.goldsaas.gold_saas.tenant;

import com.goldsaas.gold_saas.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/branches")
@RequiredArgsConstructor
public class BranchController {
    private final BranchRepository branches;
    private final AccessService access;

    @GetMapping
    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<BranchDto> list(@AuthenticationPrincipal AuthUser me) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        return branches.findByCompanyId(companyId).stream()
                .filter(b -> allowed.contains(b.getId())).map(BranchDto::from).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public BranchDto get(@PathVariable UUID id, @AuthenticationPrincipal AuthUser me) {
        UUID companyId = access.requireCompany(me);
        Set<UUID> allowed = access.accessibleBranchIds(me);
        return branches.findByIdAndCompanyId(id, companyId)
                .filter(b -> allowed.contains(b.getId()))
                .map(BranchDto::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}