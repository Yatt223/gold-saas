package com.goldsaas.gold_saas.identity;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordPolicyTest {

    @Test
    void accepteUnMotDePasseSolide() {
        assertDoesNotThrow(() -> PasswordPolicy.check("NewPassw0rd!2026", "agent@test.com"));
    }

    @Test
    void refuseCourtOuPeuVarie() {
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.check("Court1!", "a@test.com"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.check("alllowercase1234", "a@test.com"));
    }

    @Test
    void refuseMotCourantOuIdentifiant() {
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.check("Password123!", "a@test.com"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.check("MonOwner!Secret2026", "owner@test.com"));
    }
}