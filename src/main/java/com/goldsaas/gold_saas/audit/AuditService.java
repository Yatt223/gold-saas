package com.goldsaas.gold_saas.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {
    private final JdbcClient jdbc;
    private final JsonMapper mapper;

    public void record(UUID companyId, UUID actorId, String action,
                       String entityType, UUID entityId, Map<String, Object> after) {
        jdbc.sql("""
                INSERT INTO audit_events (id, company_id, actor_id, action, entity_type, entity_id, after_data)
                VALUES (:id, :c, :a, :act, :et, :ei, CAST(:after AS jsonb))
                """)
                .param("id", UUID.randomUUID())
                .param("c", companyId).param("a", actorId)
                .param("act", action).param("et", entityType).param("ei", entityId)
                .param("after", mapper.writeValueAsString(after))
                .update();
    }
}