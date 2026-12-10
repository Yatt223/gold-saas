// CommissionPolicyController.java
package com.goldsaas.gold_saas.pricing;

import com.goldsaas.gold_saas.pricing.PricingDtos.CommissionPolicyDto;
import com.goldsaas.gold_saas.pricing.PricingDtos.CommissionPolicyRequest;
import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/commission-policies")
@RequiredArgsConstructor
public class CommissionPolicyController {
    private final CommissionPolicyService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('COMMISSION_MANAGE')")
    public CommissionPolicyDto create(@AuthenticationPrincipal AuthUser me,
                                      @Valid @RequestBody CommissionPolicyRequest r) {
        return service.create(me, r);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('COMMISSION_VIEW')")
    public List<CommissionPolicyDto> list(@AuthenticationPrincipal AuthUser me) {
        return service.list(me);
    }
}