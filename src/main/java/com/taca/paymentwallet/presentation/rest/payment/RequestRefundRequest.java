package com.taca.paymentwallet.presentation.rest.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record RequestRefundRequest(
        @Positive long amount,

        @NotBlank
        @Size(max = 500)
        String reason,

        @JsonProperty("order_id")
        UUID orderId
) {
    public RequestRefundRequest(long amount, String reason) {
        this(amount, reason, null);
    }
}