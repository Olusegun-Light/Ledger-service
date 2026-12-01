package com.olusegunlight.ledger.domain;

import com.olusegunlight.ledger.common.Money;

import java.time.Instant;

public interface BalanceHistory {
    Money balanceAsOf(String accountId, Instant asOf);
}
