package com.goldsaas.gold_saas.customer;

import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
public class CustomerController {
    private final CustomerService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CUSTOMER_CREATE')")
    public CustomerDto create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CustomerRequest r) {
        return service.create(me, r);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CUSTOMER_VIEW')")
    public PageDto<CustomerDto> list(@AuthenticationPrincipal AuthUser me,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        return service.list(me, q, page, size);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_VIEW')")
    public CustomerDto get(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return service.get(me, id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    public CustomerDto update(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                              @Valid @RequestBody CustomerRequest r) {
        return service.update(me, id, r);
    }

    @PostMapping("/{id}/kyc")
    @PreAuthorize("hasAuthority('CUSTOMER_KYC_REVIEW')")
    public CustomerDto reviewKyc(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                 @Valid @RequestBody KycDecisionRequest r) {
        return service.reviewKyc(me, id, r);
    }
}