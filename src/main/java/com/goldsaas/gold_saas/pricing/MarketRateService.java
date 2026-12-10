package com.goldsaas.gold_saas.pricing;

import com.goldsaas.gold_saas.audit.AuditService;
import com.goldsaas.gold_saas.pricing.PricingDtos.MarketRateDto;
import com.goldsaas.gold_saas.pricing.PricingDtos.MarketRateRequest;
import com.goldsaas.gold_saas.security.AuthUser;
import com.goldsaas.gold_saas.tenant.AccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MarketRateService {
    private static final Duration MAX_VALIDITY = Duration.ofDays(31);

    private final MarketRateRepository rates;
    private final AccessService access;
    private final AuditService audit;

    @Transactional
    public MarketRateDto create(AuthUser me, MarketRateRequest r) {
        UUID companyId = access.requireCompany(me);
        access.loadActiveUser(me, companyId);

        Instant now = Instant.now();
        if (r.publishedAt().isAfter(now.plusSeconds(300))) throw bad("Date de publication dans le futur");
        if (!r.validUntil().isAfter(now)) throw bad("Ce cours est déjà expiré");
        if (!r.validUntil().isAfter(r.publishedAt())
                || Duration.between(r.publishedAt(), r.validUntil()).compareTo(MAX_VALIDITY) > 0) {
            throw bad("Durée de validité invalide (31 jours maximum)");
        }

        MarketRate m = new MarketRate();
        try {
            m.setCurrency(CurrencyRules.require(r.currency()));
            if (r.kind() == MarketRateKind.GOLD_PRICE) {
                if (r.unit() == null || r.quoteCurrency() != null) throw bad("Un cours de l'or exige une unité et aucune devise de cotation");
            } else {
                if (r.unit() != null || r.quoteCurrency() == null) throw bad("Un taux de change exige une devise de cotation et aucune unité");
                if (r.quoteCurrency().equals(r.currency())) throw bad("Les deux devises doivent être différentes");
                m.setQuoteCurrency(CurrencyRules.require(r.quoteCurrency()));
            }
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        m.setCompanyId(companyId);
        m.setKind(r.kind());
        m.setUnit(r.unit());
        m.setValue(r.value());
        m.setSource(r.source().trim());
        m.setPublishedAt(r.publishedAt());
        m.setValidUntil(r.validUntil());
        m.setCreatedBy(me.userId());
        m = rates.saveAndFlush(m);

        audit.record(companyId, me.userId(), "MARKET_RATE_CREATED", "MARKET_RATE", m.getId(),
                Map.of("kind", m.getKind().name(), "currency", m.getCurrency()));
        return MarketRateDto.from(m);
    }

    @Transactional
    public MarketRateDto review(AuthUser me, UUID id, RateStatus decision) {
        UUID companyId = access.requireCompany(me);
        access.loadActiveUser(me, companyId);
        if (decision == RateStatus.PENDING) throw bad("Décision invalide");

        MarketRate m = rates.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (m.getStatus() != RateStatus.PENDING) throw new ResponseStatusException(HttpStatus.CONFLICT, "Déjà traité");
        if (m.getCreatedBy().equals(me.userId())) {              // séparation des tâches
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez pas approuver votre propre saisie");
        }
        m.setStatus(decision);
        m.setReviewedBy(me.userId());
        m.setReviewedAt(Instant.now());
        m = rates.saveAndFlush(m);

        audit.record(companyId, me.userId(), "MARKET_RATE_" + decision.name(), "MARKET_RATE", m.getId(),
                Map.of("decision", decision.name()));
        return MarketRateDto.from(m);
    }

    @Transactional(readOnly = true)
    public List<MarketRateDto> list(AuthUser me, MarketRateKind kind) {
        UUID companyId = access.requireCompany(me);
        access.loadActiveUser(me, companyId);
        return rates.findByCompanyIdAndKindOrderByPublishedAtDesc(companyId, kind, PageRequest.of(0, 100))
                .stream().map(MarketRateDto::from).toList();
    }

    private ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
}