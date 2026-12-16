package com.goldsaas.gold_saas.identity;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class RefreshTokenCleanup {
    private final RefreshTokenRepository tokens;

    /** Chaque nuit : les jetons expirés depuis plus de 7 jours disparaissent. */
    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void purge() {
        tokens.deleteExpiredBefore(Instant.now().minus(Duration.ofDays(7)));
    }
}