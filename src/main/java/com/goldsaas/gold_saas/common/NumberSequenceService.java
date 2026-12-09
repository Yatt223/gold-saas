package com.goldsaas.gold_saas.common;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Year;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NumberSequenceService {
    private final JdbcClient jdbc;

    @Transactional
    public String next(UUID companyId, String prefix) {
        int year = Year.now(ZoneOffset.UTC).getValue();
        long n = jdbc.sql("""
                INSERT INTO number_sequences (company_id, prefix, seq_year, last_value)
                VALUES (:c, :p, :y, 1)
                ON CONFLICT (company_id, prefix, seq_year)
                DO UPDATE SET last_value = number_sequences.last_value + 1
                RETURNING last_value
                """)
                .param("c", companyId).param("p", prefix).param("y", year)
                .query(Long.class).single();
        return "%s-%d-%06d".formatted(prefix, year, n);
    }
}