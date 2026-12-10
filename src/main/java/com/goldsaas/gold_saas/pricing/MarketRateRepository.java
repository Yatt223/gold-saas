package com.goldsaas.gold_saas.pricing;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MarketRateRepository extends JpaRepository<MarketRate, UUID> {

    Optional<MarketRate> findByIdAndCompanyId(UUID id, UUID companyId);

    List<MarketRate> findByCompanyIdAndKindOrderByPublishedAtDesc(UUID companyId, MarketRateKind kind, Pageable p);

    /** Cours or approuvé, publié et non expiré, dans une devise donnée. */
    @Query("""
            select m from MarketRate m
            where m.companyId = :companyId and m.kind = :kind and m.status = :status
              and m.currency = :currency and m.publishedAt <= :now and m.validUntil > :now
            order by m.publishedAt desc
            """)
    List<MarketRate> usableInCurrency(@Param("companyId") UUID companyId, @Param("kind") MarketRateKind kind,
                                      @Param("status") RateStatus status, @Param("currency") String currency,
                                      @Param("now") Instant now, Pageable p);

    /** Même chose, quelle que soit la devise (repli). */
    @Query("""
            select m from MarketRate m
            where m.companyId = :companyId and m.kind = :kind and m.status = :status
              and m.publishedAt <= :now and m.validUntil > :now
            order by m.publishedAt desc
            """)
    List<MarketRate> usableAny(@Param("companyId") UUID companyId, @Param("kind") MarketRateKind kind,
                               @Param("status") RateStatus status, @Param("now") Instant now, Pageable p);

    /** Taux de change : paire exacte base → quote uniquement. */
    @Query("""
            select m from MarketRate m
            where m.companyId = :companyId and m.kind = :kind and m.status = :status
              and m.currency = :base and m.quoteCurrency = :quote
              and m.publishedAt <= :now and m.validUntil > :now
            order by m.publishedAt desc
            """)
    List<MarketRate> usablePair(@Param("companyId") UUID companyId, @Param("kind") MarketRateKind kind,
                                @Param("status") RateStatus status, @Param("base") String base,
                                @Param("quote") String quote, @Param("now") Instant now, Pageable p);
}