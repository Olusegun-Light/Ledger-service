package com.olusegunlight.ledger.idempotency.service;

import com.olusegunlight.ledger.idempotency.entity.IdempotencyRecord;
import com.olusegunlight.ledger.idempotency.repository.IdempotencyRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;

@Service
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 64;

    private final IdempotencyRecordRepository records;
    private final JsonMapper jsonMapper;

    public IdempotencyService(IdempotencyRecordRepository records, JsonMapper jsonMapper) {
        this.records = records;
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public <T> IdempotentResult <T> execute(String key, String request, Class<T> responseType, Supplier<T> action) {
        if(key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key must be 1-" + MAX_KEY_LENGTH + " characters");
        }
        String requestHash = sha256(request);

        if (records.claim(key, requestHash) == 1) {
            T response = action.get();

            records.findById(key).orElseThrow().complete(jsonMapper.writeValueAsString(response));

            return new IdempotentResult<>(response, false);
        }

        IdempotencyRecord existing = records.findById(key).orElseThrow();
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new IdempotencyKeyReusedException(key);
        }
        return new IdempotentResult<>(jsonMapper.readValue(existing.getResponseBody(), responseType), true);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
