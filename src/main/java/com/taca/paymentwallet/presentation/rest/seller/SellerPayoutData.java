package com.taca.paymentwallet.presentation.rest.seller;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

public record SellerPayoutData(
        @JsonProperty("payout_id")
        UUID payoutId,

        @JsonProperty("wallet_id")
        UUID walletId,

        @JsonProperty("shop_id")
        UUID shopId,

        long amount,
        String currency,
        String status,

        @JsonProperty("bank_account_snapshot")
        String bankAccountSnapshot,

        String provider,

        @JsonProperty("provider_ref")
        String providerRef,

        @JsonProperty("failure_code")
        String failureCode,

        @JsonProperty("requested_at")
        Instant requestedAt,

        @JsonProperty("completed_at")
        Instant completedAt
) {
}
