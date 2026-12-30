package com.taca.paymentwallet.application.result;

import java.util.List;
import java.util.Objects;

public record GetSellerPayoutsResult(
        List<GetSellerPayoutItemResult> payouts,
        int page,
        int size,
        long total,
        int totalPages
) {

    public GetSellerPayoutsResult {
        Objects.requireNonNull(payouts, "payouts must not be null");
        payouts = List.copyOf(payouts);
    }
}
