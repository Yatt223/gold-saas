package com.goldsaas.gold_saas.platform;

import com.goldsaas.gold_saas.tenant.Branch;
import com.goldsaas.gold_saas.tenant.Company;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.UUID;

public final class PlatformDtos {
    private PlatformDtos() {}

    public record CompanyRequest(@NotBlank @Size(max = 200) String legalName,
                                 @Size(max = 100) String registrationNumber) {}

    public record CompanyStatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {}

    public record OwnerRequest(@NotBlank @Email @Size(max = 200) String email,
                               @NotBlank @Size(max = 200) String fullName) {}

    public record BranchRequest(
            @NotBlank @Size(max = 30) @Pattern(regexp = "^[A-Z0-9_-]+$") String code,
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Pattern(regexp = "^[A-Z]{2}$") String countryCode,
            @NotBlank String timezone,
            @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String baseCurrency) {}

    public record CompanyDto(UUID id, String legalName, String registrationNumber, String status, Instant createdAt) {
        static CompanyDto from(Company c) {
            return new CompanyDto(c.getId(), c.getLegalName(), c.getRegistrationNumber(), c.getStatus(), c.getCreatedAt());
        }
    }

    public record PlatformBranchDto(UUID id, UUID companyId, String code, String name, String countryCode,
                                    String timezone, String baseCurrency, String status) {
        static PlatformBranchDto from(Branch b) {
            return new PlatformBranchDto(b.getId(), b.getCompanyId(), b.getCode(), b.getName(),
                    b.getCountryCode(), b.getTimezone(), b.getBaseCurrency(), b.getStatus());
        }
    }
}