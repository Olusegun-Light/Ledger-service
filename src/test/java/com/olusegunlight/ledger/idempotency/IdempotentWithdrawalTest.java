package com.olusegunlight.ledger.idempotency;

import com.jayway.jsonpath.JsonPath;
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
class IdempotentWithdrawalTest {

    private static final String SESSION = "999999270101120000123456789012";

    @Autowired
    MockMvcTester mvc;

    @Test
    void aWithdrawalMovesMoneyToTheBankAndCarriesTheReference() {
        openWalletWith("wd-move", "5000.00");

        assertThat(withdraw("payout:p1", "wallet:wd-move", "1200.00"))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"description": "Withdrawal", "reference": "%s",
                         "postings": [
                           {"accountId": "wallet:wd-move", "direction": "DEBIT", "amount": "1200.00"},
                           {"accountId": "asset:bank-settlement", "direction": "CREDIT", "amount": "1200.00"}]}
                        """.formatted(SESSION));
        assertBalance("wallet:wd-move", "3800.00");
    }

    @Test
    void retryingAWithdrawalWithTheSameKeyDebitsOnce() {
        openWalletWith("wd-once", "5000.00");

        MvcTestResult first = withdraw("payout:p2", "wallet:wd-once", "1000.00");
        MvcTestResult retry = withdraw("payout:p2", "wallet:wd-once", "1000.00");

        assertThat(first).hasHeader("Idempotent-Replayed", "false");
        assertThat(retry).hasStatus(HttpStatus.CREATED).hasHeader("Idempotent-Replayed", "true");
        assertBalance("wallet:wd-once", "4000.00");
    }

    @Test
    void aWithdrawalLargerThanTheBalanceIsRefused() {
        openWalletWith("wd-short", "100.00");

        assertThat(withdraw("payout:p3", "wallet:wd-short", "100.01"))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson().extractingPath("$.code").isEqualTo("INSUFFICIENT_FUNDS");
    }

    @Test
    void aWithdrawalWithoutAnIdempotencyKeyIsRefused() {
        openWalletWith("wd-nokey", "100.00");

        assertThat(mvc.post().uri("/api/v1/accounts/{id}/withdrawals", "wallet:wd-nokey")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "10.00", "reference": "%s"}
                        """.formatted(SESSION)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertBalance("wallet:wd-nokey", "100.00");
    }

    @Test
    void reversingAWithdrawalGivesTheMoneyBackExactlyOnce() throws Exception {
        openWalletWith("wd-back", "5000.00");
        String entryId = JsonPath.read(withdraw("payout:p4", "wallet:wd-back", "1200.00")
                .getResponse().getContentAsString(), "$.id");

        assertThat(mvc.post().uri("/api/v1/transactions/{id}/reversals", entryId))
                .hasStatus(HttpStatus.CREATED);
        assertThat(mvc.post().uri("/api/v1/transactions/{id}/reversals", entryId))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("DUPLICATE_ENTRY");
        assertBalance("wallet:wd-back", "5000.00");
    }

    @Test
    void onlyAWalletCanBeWithdrawnFrom() {
        assertThat(withdraw("payout:p5", "income:fees", "1.00"))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson().extractingPath("$.code").isEqualTo("NOT_A_WALLET");
        assertThat(withdraw("payout:p6", "wallet:nobody", "1.00"))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult withdraw(String key, String accountId, String amount) {
        return mvc.post().uri("/api/v1/accounts/{id}/withdrawals", accountId)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "%s", "reference": "%s"}
                        """.formatted(amount, SESSION))
                .exchange();
    }

    private void assertBalance(String accountId, String expected) {
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", accountId))
                .bodyJson()
                .extractingPath("$.amount").isEqualTo(expected);
    }

    private void openWalletWith(String handle, String amount) {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "%s", "name": "Test User"}
                        """.formatted(handle)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(mvc.post().uri("/api/v1/accounts/{id}/deposits", "wallet:" + handle)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "%s"}
                        """.formatted(amount)))
                .hasStatus(HttpStatus.CREATED);
    }
}
