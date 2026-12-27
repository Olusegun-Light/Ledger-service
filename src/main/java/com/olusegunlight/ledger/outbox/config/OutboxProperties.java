package com.olusegunlight.ledger.outbox.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "ledger.outbox")
public record OutboxProperties(boolean relayEnabled, Duration pollInterval, int batchSize, Duration sendTimeout) {

    public OutboxProperties {
        if (batchSize < 1)
            throw new IllegalArgumentException("ledger.outbox.batch-size must be at least 1");
    }
}
