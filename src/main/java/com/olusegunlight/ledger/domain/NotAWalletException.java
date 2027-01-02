package com.olusegunlight.ledger.domain;

public class NotAWalletException extends RuntimeException {

    public NotAWalletException(String accountId) {
        super(accountId + " is not a wallet");
    }
}
