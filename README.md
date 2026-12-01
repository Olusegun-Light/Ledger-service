# ledger-service

A double-entry ledger for a Naira wallet system — Java 25, Spring Boot 4, PostgreSQL.
Project 1 of 4 in a mini fintech backend (wallet & payments, reconciliation and a mock bank follow).

## Run it

Requires Docker.

```bash
docker compose --profile app up -d --build
open http://localhost:8080/swagger-ui.html
```

Development: `docker compose up -d` (database only), then `./mvnw spring-boot:run`.
Tests: `./mvnw test` (needs Docker — integration tests use Testcontainers).

## Architecture

```mermaid
flowchart LR
    Client -->|REST /api/v1| Controllers
    subgraph ledger-service
        Controllers --> Services
        Services --> Idempotency[Idempotency keys]
        Services --> Domain["Domain: Money, JournalEntry, EntryFactory"]
        Services --> Port["Ledger / BalanceHistory ports"]
        Port --> PostgresLedger
    end
    PostgresLedger --> DB[(PostgreSQL)]
```

The domain (`domain/`) is plain Java with no Spring imports. Persistence implements the
`Ledger` and `BalanceHistory` ports, so the double-entry rules are tested without a database.

## API

| Method | Path | |
|---|---|---|
| POST | `/api/v1/accounts` | open a wallet (201 + Location) |
| GET | `/api/v1/accounts/{id}` | account details |
| GET | `/api/v1/accounts/{id}/balance?asOf=` | current or historical balance |
| POST | `/api/v1/accounts/{id}/deposits` | deposit |
| GET | `/api/v1/accounts/{id}/statement` | every entry touching the account |
| POST | `/api/v1/transactions/transfers` | transfer with ₦25 fee — requires `Idempotency-Key` |
| POST | `/api/v1/transactions/{entryId}/reversals` | reverse an entry |

Errors are RFC 9457 `application/problem+json` with a stable `code` and the `requestId`.

## Design decisions

- **Money** is `long` kobo + currency — never floating point.
- **Double-entry**: every journal entry balances or cannot be constructed; history is append-only;
  corrections are reversals.
- **Wallets are liabilities** (money owed to customers); balances follow each account type's
  normal balance.
- **The database is the last line of defence**: row locks, unique keys and primary keys catch
  what application checks miss under concurrency.

## Failure modes handled

Each row is proven by a test. The concurrency tests were run with the fix removed to confirm
they fail without it.

| Failure | What could go wrong | How it's prevented | Proven by |
|---|---|---|---|
| Concurrent overdraft | Two spends both read ₦100, both pass the balance check, wallet goes negative | `SELECT … FOR NO KEY UPDATE` on the customer wallets inside the posting transaction; READ COMMITTED so the re-read sees committed postings | `ConcurrentTransferTest.concurrentTransfersCannotOverdrawAWallet` |
| Deadlock | A→B and B→A each lock one wallet and wait for the other | Wallets locked in a fixed global order (by id); house accounts never locked (hot account) | `ConcurrentTransferTest.transfersInBothDirectionsAtOnceKeepEveryKoboAccountedFor` |
| Money created or lost under load | Races leak or duplicate kobo | All of the above; 1,000 concurrent transfers on virtual threads, totals checked to the kobo | `TransferStressTest.aThousandConcurrentTransfersKeepEveryKoboAccountedFor` |
| Client retries a transfer | Timeout → retry → customer charged twice | `Idempotency-Key` claimed with `INSERT … ON CONFLICT DO NOTHING` in the same transaction; retries get the stored response with `Idempotent-Replayed: true` | `IdempotentTransferTest.retryingWithTheSameKeyReplaysTheFirstResponseAndMovesMoneyOnce`, `ConcurrentTransferTest.theSameKeyFiredFiveTimesAtOnceMovesMoneyOnce` |
| Key reused for a different request | A bug sends a new transfer with an old key and silently gets the old response | SHA-256 request hash stored with the key; mismatch → 422 | `IdempotentTransferTest.reusingAKeyForADifferentRequestIs422` |
| Duplicate reversal at the same moment | Both pass the "already reversed?" check and the transfer is undone twice | Deterministic reversal id + primary key; `saveAndFlush` and translate only `journal_entries_pkey` to 409 | `ConcurrentTransferTest.reversingTheSameTransferFiveTimesAtOnceReversesItOnce`, `ErrorResponsesTest.reversingTheSameEntryTwiceIs409` |
| Reversing a reversal | Undo-of-undo chains make the audit trail unreadable | Rejected with 422 `ENTRY_NOT_REVERSIBLE`; redo = post a new transaction | `ErrorResponsesTest.reversingAReversalIs422` |
| Debiting a frozen wallet | Money leaves an account under investigation | Post-No-Debit: frozen wallets reject debits but still accept credits | `PostgresLedgerTest.aFrozenWalletCannotBeDebitedButCanStillReceiveMoney` |
| Too many decimals | `10.005` silently rounded — money appears or disappears | Parsed through `BigDecimal` with an exact scale check; rejected, never rounded | `MoneyTest.rejectsMoreDecimalPlacesThanTheCurrencyAllows` |
| Unbalanced entry | Debits ≠ credits corrupts every balance | `JournalEntry` cannot be constructed unless it balances | `JournalEntryTest.rejectsUnbalancedEntry` |
| Wrong currency | Naira posted into a dollar wallet | Currency checked against the account on posting | `PostgresLedgerTest.nairaCannotBePostedIntoADollarWallet` |
| Transfer above the limit | One request drains a wallet past policy | Limit from validated `@ConfigurationProperties`; rejected before the ledger is touched | `TransactionServiceTest.aTransferAboveTheLimitNeverReachesTheLedger`, `ErrorResponsesTest.transferAboveTheLimitIs422WithTheLimit` |
| Lost update on account data | A stale copy overwrites a newer change | Optimistic locking with `@Version` | `LedgerRepositoriesTest.aStaleCopyCannotOverwriteANewerChange` |
| Internal details leaked | A 500 exposes SQL or stack traces to the caller | Generic 500 ProblemDetail; details only in logs, tied by `requestId` | `AccountControllerTest.anUnexpectedFailureIsAGeneric500` |

## Testing

About 100 tests: domain unit tests, Mockito service tests, `@WebMvcTest` slices, and
integration tests on real PostgreSQL via Testcontainers — including concurrency tests
(overdraft race, idempotent retries, 1,000 concurrent transfers on virtual threads).

## What I'd improve next

- Store `reverses_entry_id` with a UNIQUE constraint instead of encoding it in the id prefix.
- Daily balance snapshots and an index on `postings(account_id, direction)` so balance queries
  don't scan every posting.
- Publish ledger events through an outbox (Project 3) and add authentication (Project 2).

## Tech

Java 25 · Spring Boot 4.1 · Spring Data JPA / Hibernate · PostgreSQL 18 · Flyway ·
springdoc-openapi · JUnit 5 · AssertJ · Mockito · Testcontainers · Docker
