package com.goldsaas.gold_saas.pricing;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FxService {
    private final MarketRateRepository rates;

    /** Taux approuvé, publié et non expiré pour la paire exacte base -> quote. */
    @Transactional(readOnly = true)
    public Optional<MarketRate> usablePair(UUID companyId, String base, String quote) {
        List<MarketRate> l = rates.usablePair(companyId, MarketRateKind.FX_RATE, RateStatus.APPROVED,
                base, quote, Instant.now(), PageRequest.of(0, 1));
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }
}