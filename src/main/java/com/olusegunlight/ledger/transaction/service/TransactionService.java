package com.olusegunlight.ledger.transaction.service;

import com.olusegunlight.ledger.config.LedgerProperties;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.domain.EntryFactory;
import com.olusegunlight.ledger.domain.EntryNotFoundException;
import com.olusegunlight.ledger.domain.Ledger;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.domain.LedgerCommand.Transfer;
import org.springframework.stereotype.Service;
import com.olusegunlight.ledger.domain.LedgerCommand.Reversal;
import com.olusegunlight.ledger.domain.EntryNotReversibleException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    private final Ledger ledger;
    private final EntryFactory entryFactory;
    private final LedgerProperties properties;

    public TransactionService(Ledger ledger, EntryFactory entryFactory, LedgerProperties properties) {
        this.ledger = ledger;
        this.entryFactory = entryFactory;
        this.properties = properties;
    }

    public JournalEntry transfer(String fromAccountId, String toAccountId, String amount) {
        Money money = Money.fromMajor(amount, properties.currency());

        Money limit = properties.maxTransferAmountValue();
        if(money.isGreaterThan(limit)){
            throw new TransferLimitExceededException(money, limit);
        }
        JournalEntry entry = entryFactory.toEntry(new Transfer(fromAccountId, toAccountId, money, properties.transferFeeAmount()));
        ledger.post(entry);
        log.info("Transfer posted: entry={} from={} to={} amount={}", entry.id(), fromAccountId, toAccountId, money);
        return entry;
    }

    public JournalEntry reverse(String entryId) {
        JournalEntry original = ledger.findEntry(entryId).orElseThrow(() -> new EntryNotFoundException(entryId));
        if (original.id().startsWith(EntryFactory.REVERSAL_PREFIX)) {
            throw new EntryNotReversibleException(entryId);
        }
        JournalEntry reversal = entryFactory.toEntry(new Reversal(original));
        ledger.post(reversal);
        return reversal;
    }
}
