package com.goldsaas.gold_saas.customer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CustomerDto(UUID id, UUID branchId, String customerNumber, String firstName, String lastName,
                          LocalDate dateOfBirth, String nationality, String phone, String email, String address,
                          String idDocumentType, String idDocumentMasked, KycStatus kycStatus,
                          Long version, Instant createdAt) {

    static CustomerDto from(Customer c) {
        return new CustomerDto(c.getId(), c.getBranchId(), c.getCustomerNumber(), c.getFirstName(), c.getLastName(),
                c.getDateOfBirth(), c.getNationality(), c.getPhone(), c.getEmail(), c.getAddress(),
                c.getIdDocumentType(), mask(c.getIdDocumentNumber()), c.getKycStatus(),
                c.getVersion(), c.getCreatedAt());
    }

    static String mask(String s) {
        if (s == null) return null;
        if (s.length() <= 4) return "****";
        return "*".repeat(s.length() - 4) + s.substring(s.length() - 4);
    }
}