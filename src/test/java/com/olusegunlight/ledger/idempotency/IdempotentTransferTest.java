package com.olusegunlight.ledger.idempotency;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;
import com.olusegunlight.ledger.TestcontainersConfiguration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Transactional
class IdempotentTransferTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void retryingWithTheSameKeyReplaysTheFirstResponseAndMovesMoneyOnce() throws Exception {
        openWallet("idem-from");
        openWallet("idem-to");
        deposit("wallet:idem-from", "1000.00");

        MvcTestResult first = transfer("key-retry-1", "wallet:idem-from", "wallet:idem-to", "100.00");
        MvcTestResult retry = transfer("key-retry-1", "wallet:idem-from", "wallet:idem-to", "100.00");

        assertThat(first).hasStatus(HttpStatus.CREATED).hasHeader("Idempotent-Replayed", "false");
        assertThat(retry).hasStatus(HttpStatus.CREATED).hasHeader("Idempotent-Replayed", "true");
        assertThat(retry.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:idem-from"))
                .bodyJson()
                .extractingPath("$.amount").isEqualTo("875.00");
    }

    @Test
    void reusingAKeyForADifferentRequestIs422() {
        openWallet("idem-a");
        openWallet("idem-b");
        deposit("wallet:idem-a", "1000.00");

        transfer("key-reuse-1", "wallet:idem-a", "wallet:idem-b", "100.00");

        assertThat(transfer("key-reuse-1", "wallet:idem-a", "wallet:idem-b", "999.00"))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void aTransferWithoutAKeyIs400() {
        assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "wallet:x", "toAccountId": "wallet:y", "amount": "10.00"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult transfer(String key, String from, String to, String amount) {
        return mvc.post().uri("/api/v1/transactions/transfers")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "%s", "toAccountId": "%s", "amount": "%s"}
                        """.formatted(from, to, amount))
                .exchange();
    }

    private void openWallet(String handle) {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"handle\": \"" + handle + "\", \"name\": \"Test\"}"))
                .hasStatus(HttpStatus.CREATED);
    }

    private void deposit(String accountId, String amount) {
        assertThat(mvc.post().uri("/api/v1/accounts/{id}/deposits", accountId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": \"" + amount + "\"}"))
                .hasStatus(HttpStatus.CREATED);
    }
}