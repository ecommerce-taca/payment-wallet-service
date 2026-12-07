package com.taca.paymentwallet.application.query;

import com.taca.paymentwallet.domain.payout.PayoutStatus;

import java.util.UUID;

public record GetSellerPayoutsQuery(
        UUID shopId,
        int page,
        int size,
        String status
) {

    public GetSellerPayoutsQuery {
        if (shopId == null) {
            throw new IllegalArgumentException("shopId must not be null");
        }

        if (page < 1) {
            throw new IllegalArgumentException("page must be at least 1");
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }

        if (status != null && !status.isBlank()) {
            String normalized = status.trim().toUpperCase();
            try {
                PayoutStatus.valueOf(normalized);
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "status must be one of REQUESTED, PROCESSING, SUCCESS, FAILED, CANCELLED"
                );
            }
            status = normalized;
        } else {
            status = null;
        }
    }
}
