package com.goldsaas.gold_saas.customer;

import java.util.UUID;

public record BeneficiaryDto(UUID id, UUID customerId, String fullName, String phone, String email,
                             String countryCode, String relationship, String idDocumentType,
                             String idDocumentMasked, KycStatus verificationStatus, Long version) {
    static BeneficiaryDto from(Beneficiary b) {
        return new BeneficiaryDto(b.getId(), b.getCustomerId(), b.getFullName(), b.getPhone(), b.getEmail(),
                b.getCountryCode(), b.getRelationship(), b.getIdDocumentType(),
                CustomerDto.mask(b.getIdDocumentNumber()), b.getVerificationStatus(), b.getVersion());
    }
}