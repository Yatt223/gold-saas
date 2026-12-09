package com.goldsaas.gold_saas.customer;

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
@RequestMapping("/api/v1/customers/{customerId}/beneficiaries")
@RequiredArgsConstructor
public class BeneficiaryController {
    private final BeneficiaryService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BENEFICIARY_CREATE')")
    public BeneficiaryDto create(@AuthenticationPrincipal AuthUser me, @PathVariable UUID customerId,
                                 @Valid @RequestBody BeneficiaryRequest r) {
        return service.create(me, customerId, r);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('BENEFICIARY_VIEW')")
    public List<BeneficiaryDto> list(@AuthenticationPrincipal AuthUser me, @PathVariable UUID customerId) {
        return service.list(me, customerId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('BENEFICIARY_VIEW')")
    public BeneficiaryDto get(@AuthenticationPrincipal AuthUser me, @PathVariable UUID customerId,
                              @PathVariable UUID id) {
        return BeneficiaryDto.from(service.getAccessible(me, customerId, id));
    }
}