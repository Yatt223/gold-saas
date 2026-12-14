// CashBalance.java
package com.goldsaas.gold_saas.ledger;

import java.math.BigDecimal;
import java.util.UUID;

public record CashBalance(UUID branchId, String currency, BigDecimal balance) {}