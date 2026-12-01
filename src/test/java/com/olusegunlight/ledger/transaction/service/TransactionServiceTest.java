package com.olusegunlight.ledger.transaction.service;

import com.olusegunlight.ledger.common.Currency;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.config.LedgerProperties;
import com.olusegunlight.ledger.domain.EntryFactory;
import com.olusegunlight.ledger.domain.EntryNotFoundException;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.domain.Ledger;
import com.olusegunlight.ledger.domain.Posting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.olusegunlight.ledger.domain.EntryNotReversibleException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    Ledger ledger;

    TransactionService service;

    @BeforeEach
    void setUp() {
        LedgerProperties properties = new LedgerProperties(Currency.NGN, "25.00", "1000000.00");
        service = new TransactionService(ledger, new EntryFactory(), properties);
    }

    @Test
    void aTransferAboveTheLimitNeverReachesTheLedger() {
        assertThatThrownBy(() -> service.transfer("wallet:a", "wallet:b", "1000000.01"))
                .isInstanceOf(TransferLimitExceededException.class);

        verifyNoInteractions(ledger);
    }

    @Test
    void aTransferPostsOneEntryWithTheFee() {
        service.transfer("wallet:a", "wallet:b", "100.00");

        ArgumentCaptor<JournalEntry> posted = ArgumentCaptor.forClass(JournalEntry.class);
        verify(ledger).post(posted.capture());
        assertThat(posted.getValue().postings()).containsExactly(
                Posting.debit("wallet:a", naira("125.00")),
                Posting.credit("wallet:b", naira("100.00")),
                Posting.credit("income:fees", naira("25.00")));
    }

    @Test
    void reversingAnUnknownEntryPostsNothing() {
        when(ledger.findEntry("no-such-entry")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reverse("no-such-entry"))
                .isInstanceOf(EntryNotFoundException.class);

        verify(ledger, never()).post(any());
    }

    @Test
    void aReversalCannotItselfBeReversed() {
        JournalEntry reversal = JournalEntry.builder("reversal-of-entry-1", "Reversal of entry-1")
                .debit("wallet:b", naira("100.00"))
                .credit("wallet:a", naira("100.00"))
                .build();
        when(ledger.findEntry("reversal-of-entry-1")).thenReturn(Optional.of(reversal));

        assertThatThrownBy(() -> service.reverse("reversal-of-entry-1"))
                .isInstanceOf(EntryNotReversibleException.class);

        verify(ledger, never()).post(any());
    }

    private static Money naira(String amount) {
        return Money.fromMajor(amount, Currency.NGN);
    }
}