package com.taca.paymentwallet.application.port.out;

import java.util.List;
import java.util.Objects;

public record SellerPayoutPage(
        List<SellerPayoutView> payouts,
        long total,
        int totalPages
) {

    public SellerPayoutPage {
        Objects.requireNonNull(payouts, "payouts must not be null");
        payouts = List.copyOf(payouts);
    }
}
