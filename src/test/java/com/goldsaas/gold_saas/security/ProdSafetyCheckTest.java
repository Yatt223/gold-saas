package com.goldsaas.gold_saas.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProdSafetyCheckTest {

    @Test
    void refuseLeSecretDeDeveloppement() {
        assertThrows(IllegalStateException.class,
                () -> new ProdSafetyCheck("dev-only-secret-change-me-minimum-32-bytes-long"));
        assertThrows(IllegalStateException.class, () -> new ProdSafetyCheck("trop-court"));
    }

    @Test
    void accepteUnSecretLong() {
        assertDoesNotThrow(() -> new ProdSafetyCheck("x".repeat(48)));
    }
}