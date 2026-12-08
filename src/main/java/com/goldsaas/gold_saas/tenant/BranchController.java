package com.goldsaas.gold_saas.tenant;

import com.goldsaas.gold_saas.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/branches")
@RequiredArgsConstructor
public class BranchController {
    private final BranchRepository branches;

    @GetMapping
    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<BranchDto> list(@AuthenticationPrincipal AuthUser me) {
        return branches.findByCompanyId(requireCompany(me)).stream().map(BranchDto::from).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public BranchDto get(@PathVariable UUID id, @AuthenticationPrincipal AuthUser me) {
        return branches.findByIdAndCompanyId(id, requireCompany(me))
                .map(BranchDto::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private UUID requireCompany(AuthUser me) {
        if (me.companyId() == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return me.companyId();
    }
}