package com.goldsaas.gold_saas.tenant;

import java.util.UUID;

public record BranchDto(UUID id, String code, String name, String countryCode, String baseCurrency) {
    static BranchDto from(Branch b) {
        return new BranchDto(b.getId(), b.getCode(), b.getName(), b.getCountryCode(), b.getBaseCurrency());
    }
}