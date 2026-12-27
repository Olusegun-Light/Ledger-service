package com.olusegunlight.ledger.outbox;

import com.olusegunlight.ledger.TestcontainersConfiguration;
import com.olusegunlight.ledger.common.Currency;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.domain.EntryFactory;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.domain.LedgerCommand.Deposit;
import com.olusegunlight.ledger.outbox.service.LedgerEventOutbox;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({LedgerEventOutbox.class, TestcontainersConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LedgerEventOutboxGuardTest {

    @Autowired
    LedgerEventOutbox outbox;

    @Test
    void recordingOutsideATransactionIsRefused() {
        JournalEntry deposit = new EntryFactory().toEntry(new Deposit("wallet:any", Money.of(1_00, Currency.NGN)));

        assertThatThrownBy(() -> outbox.recordPosted(deposit, Instant.now()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
