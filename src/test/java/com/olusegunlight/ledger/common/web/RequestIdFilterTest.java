package com.olusegunlight.ledger.common.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.annotation.Transactional;
import com.olusegunlight.ledger.TestcontainersConfiguration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class RequestIdFilterTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void echoesTheCallersRequestId() {
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "income:fees")
                .header("X-Request-Id", "client-req-123"))
                .hasStatus(HttpStatus.OK)
                .hasHeader("X-Request-Id", "client-req-123");
    }

    @Test
    void generatesARequestIdWhenTheCallerSendsNone() {
        var result = mvc.get().uri("/api/v1/accounts/{id}/balance", "income:fees").exchange();

        assertThat(result.getResponse().getHeader("X-Request-Id"))
                .matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void replacesAnUnsafeRequestId() {
        var result = mvc.get().uri("/api/v1/accounts/{id}/balance", "income:fees")
                .header("X-Request-Id", "fake ERROR line injected").exchange();

        assertThat(result.getResponse().getHeader("X-Request-Id")).isNotEqualTo("fake ERROR line injected");
    }

    @Test
    void theRequestIdIsOnTheTransferLogLine(CapturedOutput output) {
        openWallet("log-from");
        openWallet("log-to");
        assertThat(mvc.post().uri("/api/v1/accounts/{id}/deposits", "wallet:log-from")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": \"500.00\"}"))
                .hasStatus(HttpStatus.CREATED);

        assertThat(mvc.post().uri("/api/v1/transactions/transfers")
                .header("X-Request-Id", "trace-me-42")
                .header("Idempotency-Key", "log-key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId": "wallet:log-from", "toAccountId": "wallet:log-to", "amount": "100.00"}
                        """))
                .hasStatus(HttpStatus.CREATED);

        assertThat(output.getOut()).containsPattern("\\[trace-me-42\\].*Transfer posted");
    }

    @Test
    void errorResponsesCarryTheRequestId() {
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:nobody")
                .header("X-Request-Id", "support-ticket-9"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.requestId").isEqualTo("support-ticket-9");
    }

    private void openWallet(String handle) {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"handle\": \"" + handle + "\", \"name\": \"Test\"}"))
                .hasStatus(HttpStatus.CREATED);
    }
}
