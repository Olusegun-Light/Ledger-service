package com.olusegunlight.ledger.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;
import com.olusegunlight.ledger.account.service.AccountService;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.transaction.service.TransactionService;
import com.olusegunlight.ledger.TestcontainersConfiguration;
import org.springframework.context.annotation.Import;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Transactional
class ErrorResponsesTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    AccountService accountService;

    @Autowired
    TransactionService transactionService;

    @Test
    void unknownAccountIs404ProblemDetail() {
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:nobody"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("ACCOUNT_NOT_FOUND");
    }

    @Test
    void openingTheSameWalletTwiceIs409() {
        openWallet("err-test");

        assertThat(mvc.post().uri("/api/v1/accounts")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "err-test", "name": "Again"}
                        """))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("ACCOUNT_ALREADY_EXISTS");
    }

    @Test
    void transferFromAnEmptyWalletIs422() {
        openWallet("err-empty");
        openWallet("err-target");

        assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "wallet:err-empty", "toAccountId": "wallet:err-target", "amount": "10.00"}
                        """))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("INSUFFICIENT_FUNDS");
    }

    @Test
    void malformedAmountIs400() {
        openWallet("err-amount");

        assertThat(mvc.post().uri("/api/v1/accounts/{id}/deposits", "wallet:err-amount")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": "10.005"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void reversingAnUnknownEntryIs404() {
        assertThat(mvc.post().uri("/api/v1/transactions/{id}/reversals", "no-such-entry"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("ENTRY_NOT_FOUND");
    }

    private void openWallet(String handle) {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"handle\": \"" + handle + "\", \"name\": \"Test\"}"))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void transferAboveTheLimitIs422WithTheLimit() {
        openWallet("err-big-from");
        openWallet("err-big-to");

        var response = assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "wallet:err-big-from", "toAccountId": "wallet:err-big-to", "amount": "1000000.01"}
                        """))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson();

        response.extractingPath("$.code").isEqualTo("TRANSFER_LIMIT_EXCEEDED");
        response.extractingPath("$.limit").isEqualTo("1000000.00");
    }

    @Test
    void depositWithoutAnAmountIs400NamingTheField() {
        openWallet("val-empty");

        var response = assertThat(mvc.post().uri("/api/v1/accounts/{id}/deposits", "wallet:val-empty")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson();

        response.extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
        response.extractingPath("$.errors[0].field").isEqualTo("amount");
        response.extractingPath("$.errors[0].message").isEqualTo("must not be null");
    }

    @Test
    void openAccountReportsEveryInvalidField() {
        var response = assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "Bad Handle!", "name": ""}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson();

        response.extractingPath("$.errors.length()").isEqualTo(2);
        response.extractingPath("$.errors[0].field").isEqualTo("handle");
        response.extractingPath("$.errors[1].field").isEqualTo("name");
    }

    @Test
    void openingAWalletReturnsItsLocation() {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "val-location", "name": "Located"}
                        """))
                .hasStatus(HttpStatus.CREATED)
                .hasHeader("Location", "http://localhost/api/v1/accounts/wallet:val-location");
    }

    @Test
    void transferToTheSameWalletIs400() {
        var response = assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "wallet:val-self", "toAccountId": "wallet:val-self", "amount": "100.00"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson();

        response.extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
        response.extractingPath("$.errors[0].field").isEqualTo("toAccountDifferent");
    }

    @Test
    void transferWithMissingFieldsIs400() {
        assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors.length()").isEqualTo(3);
    }

    @Test
    void reversingTheSameEntryTwiceIs409() {
        openWallet("rev-a");
        openWallet("rev-b");
        accountService.deposit("wallet:rev-a", "1000.00");
        JournalEntry transfer = transactionService.transfer("wallet:rev-a", "wallet:rev-b", "100.00");
        accountService.deposit("wallet:rev-b", "1000.00");

        assertThat(mvc.post().uri("/api/v1/transactions/{id}/reversals", transfer.id()))
                .hasStatus(HttpStatus.CREATED);

        assertThat(mvc.post().uri("/api/v1/transactions/{id}/reversals", transfer.id()))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("DUPLICATE_ENTRY");
    }

    @Test
    void reversingAReversalIs422() {
        openWallet("err-rev");
        accountService.deposit("wallet:err-rev", "100.00");
        JournalEntry deposit = accountService.statement("wallet:err-rev").getFirst();
        JournalEntry reversal = transactionService.reverse(deposit.id());

        assertThat(mvc.post().uri("/api/v1/transactions/{id}/reversals", reversal.id()))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("ENTRY_NOT_REVERSIBLE");
    }
}