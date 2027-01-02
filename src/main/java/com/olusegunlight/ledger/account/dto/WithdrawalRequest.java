package com.olusegunlight.ledger.account.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;


public record WithdrawalRequest(
        @NotNull
        @Digits(integer = 13, fraction = 2)
        @DecimalMin(value = "0.01")
        @Schema(example = "5000.00")
        String amount,

        @NotNull
        @Size(min = 1, max = 100)
        @Schema(example = "999999270101120000123456789012")
        String reference) {
}
