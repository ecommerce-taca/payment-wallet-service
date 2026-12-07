package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.port.in.GetSellerPayoutsUseCase;
import com.taca.paymentwallet.application.port.out.SellerPayoutPage;
import com.taca.paymentwallet.application.port.out.SellerPayoutReadPort;
import com.taca.paymentwallet.application.port.out.SellerPayoutView;
import com.taca.paymentwallet.application.query.GetSellerPayoutsQuery;
import com.taca.paymentwallet.application.result.GetSellerPayoutItemResult;
import com.taca.paymentwallet.application.result.GetSellerPayoutsResult;
import com.taca.paymentwallet.domain.valueobject.ShopId;

import java.util.Objects;

public class GetSellerPayoutsService implements GetSellerPayoutsUseCase {

    private final SellerPayoutReadPort sellerPayoutReadPort;

    public GetSellerPayoutsService(SellerPayoutReadPort sellerPayoutReadPort) {
        this.sellerPayoutReadPort = Objects.requireNonNull(sellerPayoutReadPort);
    }

    @Override
    public GetSellerPayoutsResult execute(GetSellerPayoutsQuery query) {
        Objects.requireNonNull(query, "query must not be null");

        SellerPayoutPage page = sellerPayoutReadPort.findByShop(
                new ShopId(query.shopId()),
                query.page(),
                query.size(),
                query.status()
        );

        return new GetSellerPayoutsResult(
                page.payouts().stream().map(this::toResult).toList(),
                query.page(),
                query.size(),
                page.total(),
                page.totalPages()
        );
    }

    private GetSellerPayoutItemResult toResult(SellerPayoutView payout) {
        return new GetSellerPayoutItemResult(
                payout.payoutId(),
                payout.walletId(),
                payout.shopId(),
                payout.amount(),
                payout.currency(),
                payout.status(),
                payout.bankAccountSnapshot(),
                payout.provider(),
                payout.providerRef(),
                payout.failureCode(),
                payout.requestedAt(),
                payout.completedAt()
        );
    }
}
