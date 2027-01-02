package com.taca.paymentwallet.presentation.rest.payment;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record RequestRefundData(
        @JsonProperty("refund_id")
        UUID refundId,

        @JsonProperty("payment_id")
        UUID paymentId,

        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("order_id")
        UUID orderId,

        long amount,

        String currency,

        String status
) {
    public RequestRefundData(UUID refundId, UUID paymentId, long amount, String currency, String status) {
        this(refundId, paymentId, null, amount, currency, status);
    }
}