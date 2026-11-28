package com.olusegunlight.ledger.transaction.controller;

import com.olusegunlight.ledger.transaction.dto.EntryResponse;
import com.olusegunlight.ledger.transaction.dto.TransferRequest;
import com.olusegunlight.ledger.transaction.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import jakarta.validation.Valid;
import com.olusegunlight.ledger.idempotency.service.IdempotencyService;
import com.olusegunlight.ledger.idempotency.service.IdempotentResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions", description = "Move money between accounts")
public class TransactionController {

    private final TransactionService transactionService;
    private final IdempotencyService idempotency;

    public TransactionController(TransactionService transactionService, IdempotencyService idempotency) {
        this.transactionService = transactionService;
        this.idempotency = idempotency;
    }

    @PostMapping("/transfers")
    @Operation(summary = "Transfer money between wallets (flat ₦25 fee)")
    public ResponseEntity<EntryResponse> transfer(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        String fingerprint = String.join("|", request.fromAccountId(), request.toAccountId(), request.amount());

        IdempotentResult<EntryResponse> result = idempotency.execute(idempotencyKey, fingerprint, EntryResponse.class,
                () -> EntryResponse.from(transactionService.transfer(
                        request.fromAccountId(), request.toAccountId(), request.amount())));

        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Idempotent-Replayed", String.valueOf(result.replayed()))
                .body(result.body());
    }

    @PostMapping("/{entryId}/reversals")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reverse a posted journal entry")
    public EntryResponse reverse(@PathVariable String entryId) {
        return EntryResponse.from(transactionService.reverse(entryId));
    }

}
