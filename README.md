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

## Failure modes handled

<!-- Your turn: write this section -->

## Testing

About 100 tests: domain unit tests, Mockito service tests, `@WebMvcTest` slices, and
integration tests on real PostgreSQL via Testcontainers — including concurrency tests
(overdraft race, idempotent retries, 1,000 concurrent transfers on virtual threads).

## Tech

Java 25 · Spring Boot 4.1 · Spring Data JPA / Hibernate · PostgreSQL 18 · Flyway ·
springdoc-openapi · JUnit 5 · AssertJ · Mockito · Testcontainers · Docker
- The   ```` (four backticks) around this block are only there so the chat can show the README's own ``` blocks. **Don't type the outer four.** The file starts at # ledger-service.
- mermaid: GitHub draws this block as a diagram automatically. IntelliJ shows it too, if you install the Mermaid plugin.
