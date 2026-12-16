package com.goldsaas.gold_saas.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class ProdSafetyCheck {
    public ProdSafetyCheck(@Value("${app.jwt.secret}") String secret) {
        if (secret == null || secret.length() < 32 || secret.contains("dev-only")) {
            throw new IllegalStateException("JWT_SECRET de production absent, trop court ou issu du développement");
        }
    }
}