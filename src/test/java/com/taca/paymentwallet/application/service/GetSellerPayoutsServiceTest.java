package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.port.out.SellerPayoutPage;
import com.taca.paymentwallet.application.port.out.SellerPayoutReadPort;
import com.taca.paymentwallet.application.port.out.SellerPayoutView;
import com.taca.paymentwallet.application.query.GetSellerPayoutsQuery;
import com.taca.paymentwallet.application.result.GetSellerPayoutsResult;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetSellerPayoutsServiceTest {

    @Test
    void shouldReturnSellerPayouts() {
        UUID shopId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        UUID payoutId = UUID.randomUUID();
        Instant requestedAt = Instant.parse("2026-12-01T02:00:00Z");

        SellerPayoutReadPort port = (requestedShopId, page, size, status) -> new SellerPayoutPage(
                List.of(
                        new SellerPayoutView(
                                payoutId,
                                walletId,
                                shopId,
                                250_000,
                                "VND",
                                "REQUESTED",
                                "VCB ****4838",
                                null,
                                null,
                                null,
                                requestedAt,
                                null
                        )
                ),
                1,
                1
        );

        GetSellerPayoutsService service = new GetSellerPayoutsService(port);
        GetSellerPayoutsResult result = service.execute(
                new GetSellerPayoutsQuery(shopId, 1, 20, null)
        );

        assertThat(result.payouts()).hasSize(1);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(20);
        assertThat(result.total()).isEqualTo(1);
        assertThat(result.totalPages()).isEqualTo(1);
        assertThat(result.payouts().getFirst().payoutId()).isEqualTo(payoutId);
        assertThat(result.payouts().getFirst().amount()).isEqualTo(250_000);
    }

    @Test
    void shouldRejectNullQuery() {
        SellerPayoutReadPort port = (shopId, page, size, status) -> new SellerPayoutPage(List.of(), 0, 0);
        GetSellerPayoutsService service = new GetSellerPayoutsService(port);

        assertThatThrownBy(() -> service.execute(null))
                .isInstanceOf(NullPointerException.class);
    }
}
