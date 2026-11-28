package com.olusegunlight.ledger.idempotency.service;

public record IdempotentResult<T>(T body, boolean replayed) {
}
