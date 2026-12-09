package com.goldsaas.gold_saas.customer;

import jakarta.validation.constraints.*;

public record BeneficiaryRequest(
        @NotBlank @Size(max = 200) String fullName,
        @Size(max = 40) String phone,
        @Email @Size(max = 200) String email,
        @Pattern(regexp = "^[A-Z]{2}$") String countryCode,
        @Size(max = 60) String relationship,
        @Size(max = 40) String idDocumentType,
        @Size(max = 80) String idDocumentNumber) {}