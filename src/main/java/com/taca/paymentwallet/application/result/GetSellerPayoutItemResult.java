package com.taca.paymentwallet.application.result;

import java.time.Instant;
import java.util.UUID;

public record GetSellerPayoutItemResult(
        UUID payoutId,
        UUID walletId,
        UUID shopId,
        long amount,
        String currency,
        String status,
        String bankAccountSnapshot,
        String provider,
        String providerRef,
        String failureCode,
        Instant requestedAt,
        Instant completedAt
) {
}
