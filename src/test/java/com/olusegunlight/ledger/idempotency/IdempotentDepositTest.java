package com.olusegunlight.ledger.idempotency;

import com.olusegunlight.ledger.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Transactional
class IdempotentDepositTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void retryingADepositWithTheSameKeyCreditsOnce() {
        openWallet("dep-once");

        MvcTestResult first = deposit("payment:pay_1", "wallet:dep-once", "5000.00");
        MvcTestResult retry = deposit("payment:pay_1", "wallet:dep-once", "5000.00");

        assertThat(first).hasStatus(HttpStatus.CREATED).hasHeader("Idempotent-Replayed", "false");
        assertThat(retry).hasStatus(HttpStatus.CREATED).hasHeader("Idempotent-Replayed", "true");
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:dep-once"))
                .bodyJson()
                .extractingPath("$.amount").isEqualTo("5000.00");
    }

    @Test
    void reusingADepositKeyForADifferentAmountIs422() {
        openWallet("dep-reuse");
        deposit("payment:pay_2", "wallet:dep-reuse", "5000.00");

        assertThat(deposit("payment:pay_2", "wallet:dep-reuse", "9000.00"))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void aDepositWithoutAKeyStillWorksForExistingClients() {
        openWallet("dep-plain");

        assertThat(mvc.post().uri("/api/v1/accounts/{id}/deposits", "wallet:dep-plain")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "100.00"}
                        """))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void theReferenceAppearsOnTheWalletStatement() {
        openWallet("dep-show");
        deposit("payment:pay_4", "wallet:dep-show", "700.00", "FLW-4");

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/statement", "wallet:dep-show"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[0].reference").isEqualTo("FLW-4");
    }

    @Test
    void reusingADepositKeyWithADifferentReferenceIs422() {
        openWallet("dep-ref");
        deposit("payment:pay_3", "wallet:dep-ref", "5000.00", "FLW-3");

        assertThat(deposit("payment:pay_3", "wallet:dep-ref", "5000.00", "FLW-OTHER"))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    private MvcTestResult deposit(String key, String accountId, String amount) {
        return mvc.post().uri("/api/v1/accounts/{id}/deposits", accountId)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "%s"}
                        """.formatted(amount))
                .exchange();
    }

    private MvcTestResult deposit(String key, String accountId, String amount, String reference) {
        return mvc.post().uri("/api/v1/accounts/{id}/deposits", accountId)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "%s", "reference": "%s"}
                        """.formatted(amount, reference))
                .exchange();
    }

    private void openWallet(String handle) {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "%s", "name": "Test User"}
                        """.formatted(handle)))
                .hasStatus(HttpStatus.CREATED);
    }
}
