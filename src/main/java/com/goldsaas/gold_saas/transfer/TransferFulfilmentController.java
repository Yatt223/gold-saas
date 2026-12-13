package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.transfer.FulfilmentDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TransferFulfilmentController {
    private final TransferFulfilmentService service;

    @GetMapping("/incoming-transfers")
    @PreAuthorize("hasAuthority('TRANSFER_VIEW')")
    public PageDto<IncomingSummary> incoming(@AuthenticationPrincipal AuthUser me,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return service.incoming(me, page, size);
    }

    @GetMapping("/incoming-transfers/{id}")
    @PreAuthorize("hasAuthority('TRANSFER_VIEW')")
    public DestinationTransferDto view(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return service.view(me, id);
    }

    @PostMapping("/incoming-transfers/{id}/receive")
    @PreAuthorize("hasAuthority('TRANSFER_RECEIVE')")
    public DestinationTransferDto receive(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return service.receive(me, id);
    }

    @PostMapping("/incoming-transfers/{id}/verify-beneficiary")
    @PreAuthorize("hasAuthority('TRANSFER_RECEIVE')")
    public DestinationTransferDto verify(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                         @Valid @RequestBody VerifyRequest r) {
        return service.verifyBeneficiary(me, id, r);
    }

    @PostMapping("/incoming-transfers/{id}/payouts")
    @PreAuthorize("hasAuthority('TRANSFER_PAYOUT')")
    public DestinationTransferDto payout(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                         @Valid @RequestBody PayoutRequest r) {
        if (key != null && (key.isBlank() || key.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key invalide");
        }
        return service.payout(me, id, key, r);
    }

    @PostMapping("/transfers/{id}/hold")
    @PreAuthorize("hasAuthority('TRANSFER_COMPLIANCE_HOLD')")
    public TransferStatusDto hold(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                  @Valid @RequestBody ReasonRequest r) {
        return service.hold(me, id, r.reason());
    }

    @PostMapping("/transfers/{id}/release")
    @PreAuthorize("hasAuthority('TRANSFER_COMPLIANCE_HOLD')")
    public TransferStatusDto release(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                                     @Valid @RequestBody ReasonRequest r) {
        return service.release(me, id, r.reason());
    }
}