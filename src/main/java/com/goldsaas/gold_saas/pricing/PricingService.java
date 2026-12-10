package com.goldsaas.gold_saas.pricing;

import com.goldsaas.gold_saas.pricing.PricingDtos.SimulationRequest;
import com.goldsaas.gold_saas.pricing.PricingDtos.SimulationResponse;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PricingService {
    private static final Pageable ONE = PageRequest.of(0, 1);

    private final AccessService access;
    private final BranchRepository branches;
    private final MarketRateRepository rates;
    private final CommissionPolicyRepository policies;

    @Transactional(readOnly = true)
    public SimulationResponse simulate(AuthUser me, SimulationRequest r) {
        UUID companyId = access.requireCompany(me);
        access.requireBranchForWrite(me, r.branchId());
        Branch branch = branches.findByIdAndCompanyId(r.branchId(), companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        String payout = r.payoutCurrency() != null ? r.payoutCurrency() : branch.getBaseCurrency();
        BigDecimal purity = purity(r);
        Instant now = Instant.now();

        MarketRate gold = first(rates.usableInCurrency(companyId, MarketRateKind.GOLD_PRICE, RateStatus.APPROVED, payout, now, ONE))
                .or(() -> first(rates.usableAny(companyId, MarketRateKind.GOLD_PRICE, RateStatus.APPROVED, now, ONE)))
                .orElseThrow(() -> unprocessable("Aucun cours de l'or approuvé et valide"));

        MarketRate fx = null;
        if (!gold.getCurrency().equals(payout)) {
            fx = first(rates.usablePair(companyId, MarketRateKind.FX_RATE, RateStatus.APPROVED,
                    gold.getCurrency(), payout, now, ONE))
                    .orElseThrow(() -> unprocessable(
                            "Aucun taux de change approuvé et valide " + gold.getCurrency() + " → " + payout));
        }

        CommissionPolicy policy = policies
                .findFirstByCompanyIdAndBranchIdAndServiceTypeAndValidFromLessThanEqualOrderByValidFromDesc(
                        companyId, branch.getId(), ServiceType.GOLD_PURCHASE, now)
                .or(() -> policies
                        .findFirstByCompanyIdAndBranchIdIsNullAndServiceTypeAndValidFromLessThanEqualOrderByValidFromDesc(
                                companyId, ServiceType.GOLD_PURCHASE, now))
                .orElseThrow(() -> unprocessable("Aucune politique de commission définie"));

        GoldValuation.Result result;
        try {
            result = GoldValuation.compute(new GoldValuation.Input(
                    r.weightGrams(), purity, gold.getValue(), gold.getUnit(), gold.getCurrency(),
                    payout, fx == null ? null : fx.getValue(),
                    policy.getRatePercent(), policy.getMode()));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        return new SimulationResponse(result, purity, gold.getId(), fx == null ? null : fx.getId(),
                policy.getId(), now);
    }

    private BigDecimal purity(SimulationRequest r) {
        if ((r.carats() == null) == (r.fineness() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez soit les carats, soit le titre en millièmes");
        }
        return r.carats() != null
                ? BigDecimal.valueOf(r.carats()).divide(BigDecimal.valueOf(24), 6, RoundingMode.HALF_EVEN)
                : r.fineness().movePointLeft(3);
    }

    private static <T> Optional<T> first(List<T> l) {
        return l.isEmpty() ? Optional.empty() : Optional.of(l.get(0));
    }

    private static ResponseStatusException unprocessable(String m) {
        return new ResponseStatusException(HttpStatus.valueOf(422), m);
    }
}