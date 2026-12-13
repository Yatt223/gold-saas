package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.customer.Beneficiary;
import com.goldsaas.gold_saas.customer.Customer;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class FulfilmentDtos {
    private FulfilmentDtos() {}

    private static BigDecimal money(BigDecimal v, String currency) {
        return v == null ? null : v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP);
    }

    public record VerifyRequest(@NotBlank @Size(max = 40) String idDocumentType,
                                @NotBlank @Size(max = 80) String idDocumentNumber) {}

    public record PayoutRequest(
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 6) BigDecimal amount,
            @NotNull UUID proofDocumentId,
            @Size(max = 200) String reference) {}

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {}

    public record PayoutDto(UUID id, BigDecimal amount, String currency, String reference,
                            UUID proofDocumentId, UUID paidBy, Instant paidAt) {
        static PayoutDto from(TransferPayout p) {
            return new PayoutDto(p.getId(), money(p.getAmount(), p.getCurrency()), p.getCurrency(),
                    p.getReference(), p.getProofDocumentId(), p.getPaidBy(), p.getPaidAt());
        }
    }

    public record BeneficiaryView(String fullName, String countryCode, String relationship,
                                  String idDocumentType, boolean identityVerified) {}

    /** Vue du bureau destinataire : le strict nécessaire pour remettre les fonds. */
    public record DestinationTransferDto(UUID id, String reference, TransferStatus status, UUID originBranchId,
                                         UUID destinationBranchId, String senderName, BeneficiaryView beneficiary,
                                         String destinationCurrency, BigDecimal destinationAmount,
                                         BigDecimal amountPaid, BigDecimal remaining, Instant createdAt,
                                         List<PayoutDto> payouts) {
        static DestinationTransferDto of(Transfer t, Customer c, Beneficiary b, List<TransferPayout> payouts) {
            String ccy = t.getDestinationCurrency();
            BigDecimal paid = payouts.stream().map(TransferPayout::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new DestinationTransferDto(t.getId(), t.getReference(), t.getStatus(), t.getOriginBranchId(),
                    t.getDestinationBranchId(), c.getFirstName() + " " + c.getLastName(),
                    new BeneficiaryView(b.getFullName(), b.getCountryCode(), b.getRelationship(),
                            b.getIdDocumentType(), t.getBeneficiaryVerifiedAt() != null),
                    ccy, money(t.getDestinationAmount(), ccy), money(paid, ccy),
                    money(t.getDestinationAmount().subtract(paid), ccy), t.getCreatedAt(),
                    payouts.stream().map(PayoutDto::from).toList());
        }
    }

    public record IncomingSummary(UUID id, String reference, TransferStatus status, UUID originBranchId,
                                  BigDecimal destinationAmount, String destinationCurrency, Instant createdAt) {
        static IncomingSummary from(Transfer t) {
            return new IncomingSummary(t.getId(), t.getReference(), t.getStatus(), t.getOriginBranchId(),
                    money(t.getDestinationAmount(), t.getDestinationCurrency()), t.getDestinationCurrency(),
                    t.getCreatedAt());
        }
    }

    public record TransferStatusDto(UUID id, String reference, TransferStatus status) {
        static TransferStatusDto of(Transfer t) {
            return new TransferStatusDto(t.getId(), t.getReference(), t.getStatus());
        }
    }
}