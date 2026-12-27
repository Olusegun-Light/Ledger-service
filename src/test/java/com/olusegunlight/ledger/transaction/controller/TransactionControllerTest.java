package com.olusegunlight.ledger.transaction.controller;

import com.olusegunlight.ledger.idempotency.service.IdempotencyService;
import com.olusegunlight.ledger.idempotency.service.IdempotentResult;
import com.olusegunlight.ledger.transaction.dto.EntryResponse;
import com.olusegunlight.ledger.transaction.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@WebMvcTest(TransactionController.class)
class TransactionControllerTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    TransactionService transactionService;

    @MockitoBean
    IdempotencyService idempotency;

    @Test
    void aReplayedTransferIs201WithTheReplayHeaderAndNeverPostsAgain() {
        EntryResponse earlier = new EntryResponse("entry-1", "Transfer", null, "NGN", List.of());
        when(idempotency.execute(eq("key-1"), anyString(), eq(EntryResponse.class), any()))
                .thenReturn(new IdempotentResult<>(earlier, true));

        assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .header("Idempotency-Key", "key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "wallet:a", "toAccountId": "wallet:b", "amount": "100.00"}
                        """))
                .hasStatus(HttpStatus.CREATED)
                .hasHeader("Idempotent-Replayed", "true")
                .bodyJson()
                .extractingPath("$.id").isEqualTo("entry-1");

        verifyNoInteractions(transactionService);
    }
}
