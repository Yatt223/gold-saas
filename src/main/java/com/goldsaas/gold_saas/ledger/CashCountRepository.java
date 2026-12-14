// CashCountRepository.java
package com.goldsaas.gold_saas.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CashCountRepository extends JpaRepository<CashCount, UUID> {}