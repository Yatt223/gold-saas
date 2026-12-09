package com.goldsaas.gold_saas.customer;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.UUID;

public record CustomerRequest(
        @NotNull UUID branchId,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @Past LocalDate dateOfBirth,
        @Pattern(regexp = "^[A-Z]{2}$") String nationality,
        @Size(max = 40) String phone,
        @Email @Size(max = 200) String email,
        @Size(max = 500) String address,
        @Size(max = 40) String idDocumentType,
        @Size(max = 80) String idDocumentNumber,
        Long version) {          // obligatoire en modification (contrôle de concurrence)
}