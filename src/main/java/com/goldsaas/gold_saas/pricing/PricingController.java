// PricingController.java
package com.goldsaas.gold_saas.pricing;

import com.goldsaas.gold_saas.pricing.PricingDtos.SimulationRequest;
import com.goldsaas.gold_saas.pricing.PricingDtos.SimulationResponse;
import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/pricing")
@RequiredArgsConstructor
public class PricingController {
    private final PricingService service;

    @PostMapping("/gold-purchase/simulation")
    @PreAuthorize("hasAuthority('PRICING_SIMULATE')")
    public SimulationResponse simulate(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody SimulationRequest r) {
        return service.simulate(me, r);
    }
}