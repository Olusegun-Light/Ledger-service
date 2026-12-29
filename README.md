# ledger-service

A double-entry ledger for a Naira wallet system — Java 25, Spring Boot 4, PostgreSQL, Kafka.
Project 1 of 4 in a mini fintech backend. It is the single source of truth for money:
[wallet-service](https://github.com/Olusegun-Light/Wallet-Service) (Project 2) calls it for every wallet, balance, deposit and transfer,
and every journal entry is published as an event that
[reconciliation-service](https://github.com/Olusegun-Light/Reconciliation-Service) (Project 3) matches against bank statements.

## Run it

Requires Docker.

```bash
docker compose --profile app up -d --build
open http://localhost:8080/swagger-ui.html
```

Development: `docker compose up -d` (Postgres on 5434, Kafka on 9092), then `./mvnw spring-boot:run`.
Tests: `./mvnw test` (needs Docker — integration tests use Testcontainers for Postgres and Kafka).

reconciliation-service joins this project's Docker network (`ledger-service_default`) to read Kafka
at `kafka:29092`, so start this stack first.

## Architecture

```mermaid
flowchart LR
    Wallet[wallet-service] -->|REST /api/v1| Controllers
    subgraph ledger-service
        Controllers --> Services
        Services --> Idempotency[Idempotency keys]
        Services --> Domain["Domain: Money, JournalEntry, EntryFactory"]
        Services --> Port["Ledger / BalanceHistory ports"]
        Port --> PostgresLedger
        PostgresLedger --> Outbox[(ledger_outbox)]
        Relay[Outbox relay, every second] --> Outbox
    end
    PostgresLedger --> DB[(PostgreSQL)]
    Relay -->|key: entry id| Kafka[(Kafka topic ledger.entry-posted, 3 partitions)]
    Kafka --> Recon[reconciliation-service]
```

The domain (`domain/`) is plain Java with no Spring imports. Persistence implements the
`Ledger` and `BalanceHistory` ports, so the double-entry rules are tested without a database.

## API

| Method | Path | |
|---|---|---|
| POST | `/api/v1/accounts` | open a wallet (201 + Location) |
| GET | `/api/v1/accounts/{id}` | account details |
| GET | `/api/v1/accounts/{id}/balance?asOf=` | current or historical balance |
| POST | `/api/v1/accounts/{id}/deposits` | deposit with an optional payment `reference` — optional `Idempotency-Key` |
| GET | `/api/v1/accounts/{id}/statement` | every entry touching the account |
| POST | `/api/v1/transactions/transfers` | transfer with ₦25 fee — requires `Idempotency-Key` |
| POST | `/api/v1/transactions/{entryId}/reversals` | reverse an entry |

Errors are RFC 9457 `application/problem+json` with a stable `code` and the `requestId`.

## Who calls the ledger

wallet-service is the ledger's client. It authenticates customers and enforces business rules,
then calls the ledger over HTTP:

| wallet-service action | Ledger call | Idempotency |
|---|---|---|
| Sign up | `POST /accounts` (wallet handle derived from the user id) | 409 on retry → wallet looks up the existing account |
| Balance | `GET /accounts/{id}/balance` | read-only |
| Card top-up credited | `POST /accounts/{id}/deposits` | `Idempotency-Key: payment:<reference>` |
| Send money | `POST /transactions/transfers` | SHA-256 of `transfer:<senderId>:<clientKey>` (64 hex chars) |

Idempotency keys are 1–64 characters; anything longer is rejected with 400. wallet-service hashes
its transfer keys to fit.

## Events

Every journal entry (deposits, transfers with their fee, reversals) is published to the Kafka topic
`ledger.entry-posted`:

```json
{
  "entryId": "e26abee1-...",
  "reference": "FLW-1767441",
  "description": "Deposit",
  "postedAt": "2026-12-27T14:03:11Z",
  "currency": "NGN",
  "postings": [
    { "accountId": "asset:bank-settlement", "direction": "DEBIT", "amountMinor": 250000 },
    { "accountId": "wallet:ada", "direction": "CREDIT", "amountMinor": 250000 }
  ]
}
```

- **Transactional outbox.** The event row is written in the same database transaction as the entry,
  so an entry is never posted without its event, and a rejected entry never produces one.
- **Relay.** A scheduled job sends unsent rows in id order (`FOR UPDATE SKIP LOCKED`, so two instances
  never send the same row) and marks them sent after Kafka acknowledges (`acks=all`).
- **Keyed by entry id**, with the event type in a header. Delivery is at-least-once: a crash between
  sending and marking can resend a row, so consumers must be idempotent (reconciliation-service is).
- Amounts are plain `long` kobo and enum values are strings, so consumers need none of the ledger's classes.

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
| Client retries a deposit | A card payment confirmed by both a webhook and the customer is credited twice | Same idempotency mechanism on deposits, keyed by the payment reference; the key stays optional for existing clients | `IdempotentDepositTest.retryingADepositWithTheSameKeyCreditsOnce`, `IdempotentDepositTest.aDepositWithoutAKeyStillWorksForExistingClients` |
| Key reused for a different request | A bug sends a new transfer or deposit with an old key and silently gets the old response | SHA-256 request hash stored with the key; mismatch → 422 | `IdempotentTransferTest.reusingAKeyForADifferentRequestIs422`, `IdempotentDepositTest.reusingADepositKeyForADifferentAmountIs422` |
| Duplicate reversal at the same moment | Both pass the "already reversed?" check and the transfer is undone twice | Deterministic reversal id + primary key; `saveAndFlush` and translate only `journal_entries_pkey` to 409 | `ConcurrentTransferTest.reversingTheSameTransferFiveTimesAtOnceReversesItOnce`, `ErrorResponsesTest.reversingTheSameEntryTwiceIs409` |
| Reversing a reversal | Undo-of-undo chains make the audit trail unreadable | Rejected with 422 `ENTRY_NOT_REVERSIBLE`; redo = post a new transaction | `ErrorResponsesTest.reversingAReversalIs422` |
| Debiting a frozen wallet | Money leaves an account under investigation | Post-No-Debit: frozen wallets reject debits but still accept credits | `PostgresLedgerTest.aFrozenWalletCannotBeDebitedButCanStillReceiveMoney` |
| Too many decimals | `10.005` silently rounded — money appears or disappears | Parsed through `BigDecimal` with an exact scale check; rejected, never rounded | `MoneyTest.rejectsMoreDecimalPlacesThanTheCurrencyAllows` |
| Unbalanced entry | Debits ≠ credits corrupts every balance | `JournalEntry` cannot be constructed unless it balances | `JournalEntryTest.rejectsUnbalancedEntry` |
| Wrong currency | Naira posted into a dollar wallet | Currency checked against the account on posting | `PostgresLedgerTest.nairaCannotBePostedIntoADollarWallet` |
| Transfer above the limit | One request drains a wallet past policy | Limit from validated `@ConfigurationProperties`; rejected before the ledger is touched | `TransactionServiceTest.aTransferAboveTheLimitNeverReachesTheLedger`, `ErrorResponsesTest.transferAboveTheLimitIs422WithTheLimit` |
| Lost update on account data | A stale copy overwrites a newer change | Optimistic locking with `@Version` | `LedgerRepositoriesTest.aStaleCopyCannotOverwriteANewerChange` |
| Ledger event lost | Entry committed but Kafka down, or the app crashes before publishing | Transactional outbox: the event row commits with the entry; the relay retries until Kafka acknowledges | `LedgerEventOutboxTest.postingADepositRecordsOneEventWithTheReference`, `OutboxRelayTest.pendingEventsArePublishedKeyedByEntryAndMarkedAsSent` |
| Event for an entry that never happened | A rejected posting still emits an event | The outbox write rolls back with the entry | `LedgerEventOutboxTest.aRejectedEntryRecordsNothing` |
| Event written outside the entry's transaction | Code calls the outbox on its own and breaks the "both or neither" rule | Outbox requires an existing transaction (`Propagation.MANDATORY`) | `LedgerEventOutboxGuardTest.recordingOutsideATransactionIsRefused` |
| Events sent again and again | Every relay round re-sends old rows | Rows are marked sent after acknowledgement and skipped afterwards | `OutboxRelayTest.publishedEventsAreNotSentAgain` |
| Topic misconfigured | A typo gives the topic one partition, so only one consumer can read | Topic declared with 3 partitions and checked against the broker | `OutboxRelayTest.theTopicIsCreatedWithThreePartitions` |
| Internal details leaked | A 500 exposes SQL or stack traces to the caller | Generic 500 ProblemDetail; details only in logs, tied by `requestId` | `AccountControllerTest.anUnexpectedFailureIsAGeneric500` |

## Testing

111 tests: domain unit tests, Mockito service tests, `@WebMvcTest` slices, and
integration tests on real PostgreSQL and Kafka via Testcontainers — including concurrency tests
(overdraft race, idempotent retries, 1,000 concurrent transfers on virtual threads) and the outbox relay.

## What I'd improve next

- Store `reverses_entry_id` with a UNIQUE constraint instead of encoding it in the id prefix.
- Daily balance snapshots and an index on `postings(account_id, direction)` so balance queries
  don't scan every posting.
- Service-to-service authentication (mTLS or client-credentials JWT). Today the ledger has no
  auth and relies on being reachable only by wallet-service (bound to 127.0.0.1 locally).
- Delete or archive outbox rows once they are published, so the table doesn't grow forever.
- A schema registry (Avro or JSON Schema) so event changes are checked for compatibility before
  they reach consumers.

## Tech

Java 25 · Spring Boot 4.1 · Spring Data JPA / Hibernate · PostgreSQL 18 · Flyway · Spring Kafka (Apache Kafka 4.4, KRaft) ·
springdoc-openapi · JUnit 5 · AssertJ · Mockito · Testcontainers · Docker
