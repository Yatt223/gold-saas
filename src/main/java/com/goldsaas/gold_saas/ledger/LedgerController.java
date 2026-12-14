package com.goldsaas.gold_saas.ledger;

import com.goldsaas.gold_saas.common.PageDto;
import com.goldsaas.gold_saas.ledger.LedgerDtos.*;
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
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class LedgerController {
    private final CashLedgerService cash;
    private final GoldStockService stock;

    @GetMapping("/cash/balances")
    @PreAuthorize("hasAuthority('CASH_VIEW')")
    public List<CashBalanceDto> cashBalances(@AuthenticationPrincipal AuthUser me) {
        return cash.balances(me);
    }

    @GetMapping("/cash/entries")
    @PreAuthorize("hasAuthority('CASH_VIEW')")
    public PageDto<CashEntryDto> cashJournal(@AuthenticationPrincipal AuthUser me, @RequestParam UUID branchId,
                                             @RequestParam String currency,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return cash.journal(me, branchId, currency, page, size);
    }

    @PostMapping("/cash/movements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CASH_MANAGE')")
    public CashEntryDto movement(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CashMovementRequest r) {
        return cash.movement(me, r);
    }

    @PostMapping("/cash/counts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CASH_COUNT')")
    public CashCountDto count(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody CashCountRequest r) {
        return cash.count(me, r);
    }

    @GetMapping("/gold-stock/balances")
    @PreAuthorize("hasAuthority('STOCK_VIEW')")
    public List<StockBalanceDto> stockBalances(@AuthenticationPrincipal AuthUser me) {
        return stock.balances(me);
    }

    @GetMapping("/gold-stock/entries")
    @PreAuthorize("hasAuthority('STOCK_VIEW')")
    public PageDto<StockEntryDto> stockJournal(@AuthenticationPrincipal AuthUser me, @RequestParam UUID branchId,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return stock.journal(me, branchId, page, size);
    }

    @PostMapping("/gold-stock/dispatches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('STOCK_MANAGE')")
    public StockEntryDto dispatch(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody DispatchRequest r) {
        return stock.dispatch(me, r);
    }
}