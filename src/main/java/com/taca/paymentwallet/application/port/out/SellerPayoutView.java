package com.taca.paymentwallet.application.port.out;

import java.time.Instant;
import java.util.UUID;

public record SellerPayoutView(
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
