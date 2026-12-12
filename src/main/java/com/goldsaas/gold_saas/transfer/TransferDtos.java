package com.goldsaas.gold_saas.transfer;

import com.goldsaas.gold_saas.pricing.CommissionMode;
import com.goldsaas.gold_saas.pricing.CurrencyRules;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TransferDtos {
    private TransferDtos() {}

    private static BigDecimal money(BigDecimal v, String currency) {
        return v == null ? null : v.setScale(CurrencyRules.scale(currency), RoundingMode.HALF_UP);
    }

    public record CreateTransferRequest(
            @NotNull UUID customerId,
            @NotNull UUID beneficiaryId,
            @NotNull UUID destinationBranchId,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 6) BigDecimal amount,
            @Pattern(regexp = "^[A-Z]{3}$") String destinationCurrency) {}

    public record FromLineRequest(@Pattern(regexp = "^[A-Z]{3}$") String destinationCurrency) {}

    public record DecisionRequest(@NotNull ApprovalDecision decision, @Size(max = 500) String reason) {}

    public record CancelRequest(@NotBlank @Size(max = 500) String reason) {}

    public record ThresholdRequest(
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 18, fraction = 6)
            BigDecimal dualApprovalFrom) {}

    public record ThresholdDto(String currency, BigDecimal dualApprovalFrom) {
        static ThresholdDto from(ApprovalThreshold t) {
            return new ThresholdDto(t.getCurrency(), money(t.getDualApprovalFrom(), t.getCurrency()));
        }
    }

    public record ApprovalDto(UUID approverId, ApprovalDecision decision, String reason, Instant decidedAt) {
        static ApprovalDto from(TransferApproval a) {
            return new ApprovalDto(a.getApproverId(), a.getDecision(), a.getReason(), a.getDecidedAt());
        }
    }

    public record EventDto(String eventType, UUID actorId, TransferStatus fromStatus, TransferStatus toStatus,
                           String reason, Instant createdAt) {
        static EventDto from(TransferEvent e) {
            return new EventDto(e.getEventType(), e.getActorId(), e.getFromStatus(), e.getToStatus(),
                    e.getReason(), e.getCreatedAt());
        }
    }

    public record TransferDto(UUID id, String reference, TransferSource sourceType, UUID settlementLineId,
                              UUID customerId, UUID beneficiaryId, UUID originBranchId, UUID destinationBranchId,
                              String originCurrency, BigDecimal principalAmount, BigDecimal feePercent,
                              CommissionMode feeMode, BigDecimal feeAmount, BigDecimal netAmount,
                              BigDecimal totalCollected, String destinationCurrency, BigDecimal fxRate,
                              BigDecimal destinationAmount, TransferStatus status, int requiredApprovals,
                              Instant createdAt, List<ApprovalDto> approvals, List<EventDto> history) {
        static TransferDto from(Transfer t, List<TransferApproval> approvals, List<TransferEvent> events) {
            String o = t.getOriginCurrency();
            return new TransferDto(t.getId(), t.getReference(), t.getSourceType(), t.getSettlementLineId(),
                    t.getCustomerId(), t.getBeneficiaryId(), t.getOriginBranchId(), t.getDestinationBranchId(),
                    o, money(t.getPrincipalAmount(), o), t.getFeePercent(), t.getFeeMode(),
                    money(t.getFeeAmount(), o), money(t.getNetAmount(), o), money(t.getTotalCollected(), o),
                    t.getDestinationCurrency(), t.getFxRate(),
                    money(t.getDestinationAmount(), t.getDestinationCurrency()), t.getStatus(),
                    t.getRequiredApprovals(), t.getCreatedAt(),
                    approvals.stream().map(ApprovalDto::from).toList(),
                    events.stream().map(EventDto::from).toList());
        }
    }

    public record TransferSummary(UUID id, String reference, TransferStatus status, UUID originBranchId,
                                  UUID destinationBranchId, BigDecimal principalAmount, String originCurrency,
                                  Instant createdAt) {
        static TransferSummary from(Transfer t) {
            return new TransferSummary(t.getId(), t.getReference(), t.getStatus(), t.getOriginBranchId(),
                    t.getDestinationBranchId(), money(t.getPrincipalAmount(), t.getOriginCurrency()),
                    t.getOriginCurrency(), t.getCreatedAt());
        }
    }
}