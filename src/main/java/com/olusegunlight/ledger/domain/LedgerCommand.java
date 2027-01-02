package com.olusegunlight.ledger.domain;

import com.olusegunlight.ledger.common.Money;

public sealed interface LedgerCommand {

    record Deposit(String walletId, Money amount, String reference) implements LedgerCommand {
        public Deposit(String walletId, Money amount) {
            this(walletId, amount, null);
        }
    }
    record Withdrawal(String walletId, Money amount, String reference) implements LedgerCommand {
        public Withdrawal(String walletId, Money amount) {
            this(walletId, amount, null);
        }
    }

    record Transfer(String fromWalletId, String toWalletId, Money amount, Money fee) implements LedgerCommand {}

    record Reversal(JournalEntry original) implements LedgerCommand {}
}
