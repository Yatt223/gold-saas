package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.transfer.TransferDtos.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Validated
public class TransferController {
    private final TransferService service;
    private final ApprovalThresholdService thresholdService;

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TRANSFER_CREATE')")
    public TransferDto create(@AuthenticationPrincipal AuthUser me,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key,
                              @Valid @RequestBody CreateTransferRequest r) {
        if (key != null && (key.isBlank() || key.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key invalide");
        }
        return service.createCashTransfer(me, key, r);
    }

    @PostMapping("/gold-purchases/{purchaseId}/settlement/lines/{lineId}/transfer")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TRANSFER_CREATE')")
    public TransferDto createFromLine(@AuthenticationPrincipal AuthUser me, @PathVariable UUID purchaseId,
                                      @PathVariable UUID lineId,
                                      @Valid @RequestBody(required = false) FromLineRequest r) {
        return service.createFromLine(me, purchaseId, lineId, r == null ? null : r.destinationCurrency());
    }

    @GetMapping("/transfers/{id}")
    @PreAuthorize("hasAuthority('TRANSFER_VIEW')")
    public TransferDto get(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        return service.get(me, id);
    }

    @GetMapping("/transfers")
    @PreAuthorize("hasAuthority('TRANSFER_VIEW')")
    public PageDto<TransferSummary> list(@AuthenticationPrincipal AuthUser me,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return service.list(me, page, size);
    }

    @PostMapping("/transfers/{id}/decision")
    @PreAuthorize("hasAuthority('TRANSFER_APPROVE')")
    public TransferDto decide(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                              @Valid @RequestBody DecisionRequest r) {
        return service.decide(me, id, r.decision(), r.reason());
    }

    @PostMapping("/transfers/{id}/cancel")
    @PreAuthorize("hasAuthority('TRANSFER_CANCEL')")
    public TransferDto cancel(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
                              @Valid @RequestBody CancelRequest r) {
        return service.cancel(me, id, r.reason());
    }

    @PutMapping("/approval-thresholds/{currency}")
    @PreAuthorize("hasAuthority('TRANSFER_LIMIT_MANAGE')")
    public ThresholdDto setThreshold(@AuthenticationPrincipal AuthUser me,
                                     @PathVariable @Pattern(regexp = "^[A-Z]{3}$") String currency,
                                     @Valid @RequestBody ThresholdRequest r) {
        return thresholdService.set(me, currency, r.dualApprovalFrom());
    }

    @GetMapping("/approval-thresholds")
    @PreAuthorize("hasAuthority('TRANSFER_VIEW')")
    public List<ThresholdDto> thresholds(@AuthenticationPrincipal AuthUser me) {
        return thresholdService.list(me);
    }
}