package com.goldsaas.gold_saas.security;

import java.util.UUID;

public record AuthUser(UUID userId, UUID companyId) {}