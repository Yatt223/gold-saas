// StockBalance.java
package com.goldsaas.gold_saas.ledger;

import java.math.BigDecimal;
import java.util.UUID;

public record StockBalance(UUID branchId, BigDecimal weightGrams, BigDecimal fineGrams) {}