package com.olusegunlight.ledger.outbox;

import com.olusegunlight.ledger.TestcontainersConfiguration;
import com.olusegunlight.ledger.common.Currency;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.domain.AccountType;
import com.olusegunlight.ledger.domain.EntryFactory;
import com.olusegunlight.ledger.domain.InsufficientFundsException;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.domain.LedgerAccount;
import com.olusegunlight.ledger.domain.LedgerCommand.Deposit;
import com.olusegunlight.ledger.domain.LedgerCommand.Transfer;
import com.olusegunlight.ledger.outbox.entity.OutboxMessage;
import com.olusegunlight.ledger.outbox.event.LedgerEntryPosted;
import com.olusegunlight.ledger.outbox.event.LedgerEntryPosted.PostingLine;
import com.olusegunlight.ledger.outbox.repository.OutboxMessageRepository;
import com.olusegunlight.ledger.outbox.service.LedgerEventOutbox;
import com.olusegunlight.ledger.persistence.PostgresLedger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresLedger.class, LedgerEventOutbox.class, TestcontainersConfiguration.class})
class LedgerEventOutboxTest {

    @Autowired
    PostgresLedger ledger;

    @Autowired
    OutboxMessageRepository messages;

    private final EntryFactory factory = new EntryFactory();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void openWallets() {
        ledger.openAccount(new LedgerAccount("wallet:out-a", "Out A", AccountType.LIABILITY, Currency.NGN));
        ledger.openAccount(new LedgerAccount("wallet:out-b", "Out B", AccountType.LIABILITY, Currency.NGN));
    }

    @Test
    void postingADepositRecordsOneEventWithTheReference() {
        JournalEntry deposit = factory.toEntry(new Deposit("wallet:out-a", naira(5_000_00), "FLW-1"));

        ledger.post(deposit);

        List<OutboxMessage> recorded = messages.findByEntryId(deposit.id());
        assertThat(recorded).singleElement().satisfies(message -> {
            assertThat(message.getEventType()).isEqualTo("ledger.entry-posted");
            assertThat(message.getPublishedAt()).isNull();
        });
        LedgerEntryPosted event = json.readValue(recorded.getFirst().getPayload(), LedgerEntryPosted.class);
        assertThat(event.reference()).isEqualTo("FLW-1");
        assertThat(event.currency()).isEqualTo("NGN");
        assertThat(event.postings()).containsExactly(
                new PostingLine("asset:bank-settlement", "DEBIT", 5_000_00),
                new PostingLine("wallet:out-a", "CREDIT", 5_000_00));
    }

    @Test
    void aRejectedEntryRecordsNothing() {
        JournalEntry overdraw = factory.toEntry(
                new Transfer("wallet:out-a", "wallet:out-b", naira(100_00), naira(0)));

        assertThatThrownBy(() -> ledger.post(overdraw)).isInstanceOf(InsufficientFundsException.class);

        assertThat(messages.findByEntryId(overdraw.id())).isEmpty();
    }

    private static Money naira(long kobo) {
        return Money.of(kobo, Currency.NGN);
    }
}
