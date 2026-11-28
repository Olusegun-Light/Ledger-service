package com.olusegunlight.ledger.idempotency.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord {

    @Id
    @Column(name = "idempotency_key")
    private String key;

    @Column(nullable = false, length = 64)
    private String requestHash;

    @Column(columnDefinition = "text")
    private String responseBody;

    @Column(nullable = false, updatable = false, insertable = false)
    private Instant createdAt;

    protected IdempotencyRecord() {}

    public void complete(String responseBody) {
        this.responseBody = responseBody;
    }

    public String getKey() {
        return key;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

}
