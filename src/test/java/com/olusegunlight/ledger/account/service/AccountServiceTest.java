package com.olusegunlight.ledger.account.service;

import com.olusegunlight.ledger.common.Currency;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.config.LedgerProperties;
import com.olusegunlight.ledger.domain.EntryFactory;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.domain.Ledger;
import com.olusegunlight.ledger.domain.Posting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    Ledger ledger;

    AccountService service;

    @BeforeEach
    void setUp() {
        LedgerProperties properties = new LedgerProperties(Currency.NGN, "25.00", "1000000.00");
        service = new AccountService(ledger, new EntryFactory(), properties);
    }

    @Test
    void aDepositPostsOneEntryAndReturnsTheNewBalance() {
        when(ledger.balanceOf("wallet:a")).thenReturn(naira("1500.00"));

        Money balance = service.deposit("wallet:a", "500.00");

        ArgumentCaptor<JournalEntry> posted = ArgumentCaptor.forClass(JournalEntry.class);
        verify(ledger).post(posted.capture());
        assertThat(posted.getValue().postings()).containsExactly(
                Posting.debit(EntryFactory.SETTLEMENT_ACCOUNT, naira("500.00")),
                Posting.credit("wallet:a", naira("500.00")));
        assertThat(balance).isEqualTo(naira("1500.00"));
    }

    private static Money naira(String amount) {
        return Money.fromMajor(amount, Currency.NGN);
    }
}