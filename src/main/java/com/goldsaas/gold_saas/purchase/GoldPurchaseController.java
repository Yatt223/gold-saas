package com.goldsaas.gold_saas.purchase;

import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.purchase.PurchaseDtos.*;
import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gold-purchases")
@RequiredArgsConstructor
public class GoldPurchaseController {
    private final GoldPurchaseService service;
    private final SettlementService settlement;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_CREATE')")
    public PurchaseDto create(@AuthenticationPrincipal AuthUser me,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key,
                              @Valid @RequestBody CreatePurchaseRequest r) {
        if (key != null && (key.isBlank() || key.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key invalide");
        }
        return service.create(me, key, r);
    }

    @PostMapping("/{id}/quotes")
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_CREATE')")
    public PurchaseDto requote(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                               @Valid @RequestBody QuoteInput in) {
        return service.requote(me, id, in);
    }

    @PostMapping("/{id}/decision")
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_ACCEPT')")
    public PurchaseDto decide(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                              @Valid @RequestBody DecisionRequest r) {
        return service.decide(me, id, r);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_VIEW')")
    public PurchaseDto get(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return service.get(me, id);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_VIEW')")
    public PageDto<PurchaseSummary> list(@AuthenticationPrincipal AuthUser me,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return service.list(me, page, size);
    }

    @PutMapping("/{id}/settlement")
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_SETTLE')")
    public PurchaseDto plan(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                            @Valid @RequestBody SettlementRequest r) {
        return settlement.plan(me, id, r);
    }

    @PostMapping("/{id}/settlement/lines/{lineId}/pay")
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_PAYOUT')")
    public PurchaseDto pay(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id, @PathVariable UUID lineId) {
        return settlement.payCash(me, id, lineId);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('GOLD_PURCHASE_CANCEL')")
    public PurchaseDto cancel(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                              @Valid @RequestBody CancelRequest r) {
        return settlement.cancel(me, id, r.reason());
    }
}