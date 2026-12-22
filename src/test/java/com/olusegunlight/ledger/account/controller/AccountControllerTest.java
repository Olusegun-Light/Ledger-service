package com.olusegunlight.ledger.account.controller;

import com.olusegunlight.ledger.account.service.AccountService;
import com.olusegunlight.ledger.common.Currency;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.domain.AccountNotFoundException;
import com.olusegunlight.ledger.domain.AccountType;
import com.olusegunlight.ledger.domain.LedgerAccount;
import com.olusegunlight.ledger.idempotency.service.IdempotencyService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@WebMvcTest(AccountController.class)
class AccountControllerTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    AccountService accountService;

    @MockitoBean
    IdempotencyService idempotencyService;

    @Test
    void openingAWalletReturns201WithALocation() {
        when(accountService.openWallet("tunde", "Tunde Bakare"))
                .thenReturn(new LedgerAccount("wallet:tunde", "Tunde Bakare", AccountType.LIABILITY, Currency.NGN));

        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "tunde", "name": "Tunde Bakare"}
                        """))
                .hasStatus(HttpStatus.CREATED)
                .hasHeader("Location", "http://localhost/api/v1/accounts/wallet:tunde")
                .bodyJson()
                .extractingPath("$.id").isEqualTo("wallet:tunde");
    }

    @Test
    void anInvalidHandleIs400AndNeverReachesTheService() {
        assertThat(mvc.post().uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"handle": "Tunde!", "name": "Tunde Bakare"}
                        """))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].field").isEqualTo("handle");

        verifyNoInteractions(accountService);
    }

    @Test
    void anUnknownAccountIs404() {
        when(accountService.balanceOf("wallet:ghost")).thenThrow(new AccountNotFoundException("wallet:ghost"));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:ghost"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.code").isEqualTo("ACCOUNT_NOT_FOUND");
    }

    @Test
    void anUnexpectedFailureIsAGeneric500() {
        when(accountService.balanceOf("wallet:a")).thenThrow(new IllegalStateException("connection reset"));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:a"))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .satisfies(body -> {
                    assertThat(body).extractingPath("$.title").isEqualTo("Internal error");
                    assertThat(body).extractingPath("$.detail").asString().doesNotContain("connection reset");
                });
    }

    @Test
    void everyResponseCarriesARequestId() {
        when(accountService.balanceOf("wallet:a")).thenThrow(new AccountNotFoundException("wallet:a"));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance", "wallet:a").header("X-Request-Id", "req-123"))
                .hasHeader("X-Request-Id", "req-123")
                .bodyJson()
                .extractingPath("$.requestId").isEqualTo("req-123");
    }

    @Test
    void asOfAsksTheServiceForAHistoricalBalance() {
        Instant noon = Instant.parse("2026-11-30T12:00:00Z");
        when(accountService.balanceAsOf("wallet:a", noon)).thenReturn(Money.fromMajor("100.00", Currency.NGN));

        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance?asOf={asOf}", "wallet:a", "2026-11-30T12:00:00Z"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.amount").isEqualTo("100.00");
    }

    @Test
    void aMalformedAsOfIs400() {
        assertThat(mvc.get().uri("/api/v1/accounts/{id}/balance?asOf={asOf}", "wallet:a", "yesterday"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        verifyNoInteractions(accountService);
    }
}
