// MarketRateController.java
package com.goldsaas.gold_saas.pricing;

import com.goldsaas.gold_saas.pricing.PricingDtos.*;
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
@RequestMapping("/api/v1/market-rates")
@RequiredArgsConstructor
public class MarketRateController {
    private final MarketRateService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MARKET_RATE_CREATE')")
    public MarketRateDto create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody MarketRateRequest r) {
        return service.create(me, r);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('MARKET_RATE_VIEW')")
    public List<MarketRateDto> list(@AuthenticationPrincipal AuthUser me, @RequestParam MarketRateKind kind) {
        return service.list(me, kind);
    }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasAuthority('MARKET_RATE_APPROVE')")
    public MarketRateDto review(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                @Valid @RequestBody ReviewRequest r) {
        return service.review(me, id, r.decision());
    }
}