package com.goldsaas.gold_saas.customer;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record KycDecisionRequest(@NotNull KycStatus status, @Size(max = 500) String reason) {}