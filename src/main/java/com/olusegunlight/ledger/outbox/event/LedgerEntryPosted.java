package com.olusegunlight.ledger.outbox.event;

import com.olusegunlight.ledger.domain.JournalEntry;

import java.time.Instant;
import java.util.List;

public record LedgerEntryPosted(String entryId, String reference, String description, Instant postedAt,
                                String currency, List<PostingLine> postings) {

    public static final String TYPE = "ledger.entry-posted";

    public record PostingLine(String accountId, String direction, long amountMinor) {
    }

    public static LedgerEntryPosted from(JournalEntry entry, Instant postedAt) {
        List<PostingLine> lines = entry.postings().stream()
                .map(posting -> new PostingLine(posting.accountId(), posting.direction().name(),
                        posting.amount().minorUnits()))
                .toList();
        return new LedgerEntryPosted(entry.id(), entry.reference(), entry.description(), postedAt,
                entry.currency().name(), lines);
    }
}
