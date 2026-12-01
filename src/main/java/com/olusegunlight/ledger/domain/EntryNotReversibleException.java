package com.olusegunlight.ledger.domain;

public class EntryNotReversibleException extends RuntimeException {
    public EntryNotReversibleException(String entryId) {

        super("Journal entry " + entryId + " is a reversal and cannot be reversed");
    }
}
