package com.olusegunlight.ledger.persistence;

import com.olusegunlight.ledger.account.entity.AccountEntity;
import com.olusegunlight.ledger.account.repository.AccountRepository;
import com.olusegunlight.ledger.common.CurrencyMismatchException;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.domain.AccountAlreadyExistsException;
import com.olusegunlight.ledger.domain.AccountNotActiveException;
import com.olusegunlight.ledger.domain.AccountStatus;
import com.olusegunlight.ledger.domain.AccountType;
import com.olusegunlight.ledger.domain.BalanceHistory;
import com.olusegunlight.ledger.domain.Direction;
import com.olusegunlight.ledger.domain.DuplicateEntryException;
import com.olusegunlight.ledger.domain.InsufficientFundsException;
import com.olusegunlight.ledger.domain.JournalEntry;
import com.olusegunlight.ledger.domain.Ledger;
import com.olusegunlight.ledger.domain.LedgerAccount;
import com.olusegunlight.ledger.domain.Posting;
import com.olusegunlight.ledger.outbox.service.LedgerEventOutbox;
import com.olusegunlight.ledger.transaction.entity.JournalEntryEntity;
import com.olusegunlight.ledger.transaction.repository.JournalEntryRepository;
import com.olusegunlight.ledger.transaction.repository.PostingRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
@Transactional(readOnly = true)
public class PostgresLedger implements Ledger, BalanceHistory {

    private static final String ENTRY_PRIMARY_KEY = "journal_entries_pkey";

    private final AccountRepository accounts;
    private final JournalEntryRepository journalEntries;
    private final PostingRepository postings;
    private final LedgerEventOutbox outbox;

    public PostgresLedger(AccountRepository accounts, JournalEntryRepository journalEntries,
                          PostingRepository postings,  LedgerEventOutbox outbox) {
        this.accounts = accounts;
        this.journalEntries = journalEntries;
        this.postings = postings;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void openAccount(LedgerAccount account) {
        if (accounts.existsById(account.id())) {
            throw new AccountAlreadyExistsException(account.id());
        }
        accounts.save(AccountEntity.from(account));
    }

    @Override
    public Optional<LedgerAccount> findAccount(String accountId) {
        return accounts.findById(accountId).map(AccountEntity::toDomain);
    }

    @Override
    @Transactional
    public void post(JournalEntry entry) {
        if (journalEntries.existsById(entry.id())) {
            throw new DuplicateEntryException(entry.id());
        }

        List<LedgerAccount> involved = entry.accountIds().stream().map(this::getAccount).toList();
        for (LedgerAccount account : involved) {
            if (account.currency() != entry.currency()) {
                throw new CurrencyMismatchException(account.currency(), entry.currency());
            }
        }

        List<String> wallets = involved.stream()
                .filter(account -> account.type() == AccountType.LIABILITY)
                .map(LedgerAccount::id)
                .toList();
        accounts.lockAllById(wallets);

        for (LedgerAccount account : involved) {
            if (account.type() != AccountType.LIABILITY) {
                continue;
            }
            if (!inEntry(entry, account, Direction.DEBIT).isZero()) {
                AccountStatus status = accounts.findStatusById(account.id());
                if (status != AccountStatus.ACTIVE) {
                    throw new AccountNotActiveException(account.id(), status);
                }
            }
            if (balanceAfter(account, entry).isNegative()) {
                throw new InsufficientFundsException(account.id());
            }
        }

        JournalEntryEntity saved;
        try {
            saved = journalEntries.saveAndFlush(JournalEntryEntity.from(entry));
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && ENTRY_PRIMARY_KEY.equals(violation.getConstraintName())) {
                throw new DuplicateEntryException(entry.id());
            }
            throw e;
        }
        outbox.recordPosted(entry, saved.getCreatedAt());
    }

    @Override
    public Money balanceOf(String accountId) {
        LedgerAccount account = getAccount(accountId);
        return account.type().balanceFrom(stored(account, Direction.DEBIT), stored(account, Direction.CREDIT));
    }

    @Override
    public Money balanceAsOf(String accountId, Instant asOf) {
        LedgerAccount account = getAccount(accountId);
        Money debits = Money.of(postings.sumAmountsAsOf(accountId, Direction.DEBIT, asOf), account.currency());
        Money credits = Money.of(postings.sumAmountsAsOf(accountId, Direction.CREDIT, asOf), account.currency());

        return account.type().balanceFrom(debits, credits);
    }

    @Override
    public Optional<JournalEntry> findEntry(String entryId) {
        return journalEntries.findById(entryId).map(JournalEntryEntity::toDomain);
    }

    @Override
    public List<JournalEntry> entriesFor(String accountId) {
        return journalEntries.findAllTouchingAccount(accountId).stream().map(JournalEntryEntity::toDomain).toList();
    }

    private Money balanceAfter(LedgerAccount account, JournalEntry entry) {
        Money debits = stored(account, Direction.DEBIT).plus(inEntry(entry, account, Direction.DEBIT));
        Money credits = stored(account, Direction.CREDIT).plus(inEntry(entry, account, Direction.CREDIT));
        return account.type().balanceFrom(debits, credits);
    }

    private Money stored(LedgerAccount account, Direction direction) {
        return Money.of(postings.sumAmounts(account.id(), direction), account.currency());
    }

    private static Money inEntry(JournalEntry entry, LedgerAccount account, Direction direction) {
        return entry.postings().stream().filter(posting -> posting.accountId().equals(account.id())).filter(posting -> posting.direction() == direction).map(Posting::amount).reduce(Money.zero(account.currency()), Money::plus);
    }


}
