package com.taca.paymentwallet.presentation.rest.seller;

import com.taca.paymentwallet.application.port.in.GetSellerPayoutsUseCase;
import com.taca.paymentwallet.application.query.GetSellerPayoutsQuery;
import com.taca.paymentwallet.application.result.GetSellerPayoutItemResult;
import com.taca.paymentwallet.application.result.GetSellerPayoutsResult;
import com.taca.paymentwallet.application.security.SellerAccessPolicy;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/seller")
public class SellerPayoutController {

    private final GetSellerPayoutsUseCase getSellerPayoutsUseCase;
    private final SellerAccessPolicy sellerAccessPolicy;

    public SellerPayoutController(
            GetSellerPayoutsUseCase getSellerPayoutsUseCase,
            SellerAccessPolicy sellerAccessPolicy
    ) {
        this.getSellerPayoutsUseCase = Objects.requireNonNull(getSellerPayoutsUseCase);
        this.sellerAccessPolicy = Objects.requireNonNull(sellerAccessPolicy);
    }

    @GetMapping("/payouts")
    public ResponseEntity<SellerPayoutsResponse> getPayouts(
            @RequestHeader("X-Request-ID") String requestId,
            @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String size,
            @RequestParam(required = false) String status
    ) {
        UUID shopId = sellerAccessPolicy.requireSellerShopId();

        GetSellerPayoutsQuery query = new GetSellerPayoutsQuery(
                shopId,
                parseInteger(page, "page"),
                parseInteger(size, "size"),
                status
        );

        GetSellerPayoutsResult result = getSellerPayoutsUseCase.execute(query);

        return ResponseEntity.ok(
                new SellerPayoutsResponse(
                        result.payouts().stream().map(this::toData).toList(),
                        new SellerPayoutsMeta(
                                requestId,
                                result.page(),
                                result.size(),
                                result.total(),
                                result.totalPages()
                        )
                )
        );
    }

    private int parseInteger(String value, String name) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be a valid integer");
        }
    }

    private SellerPayoutData toData(GetSellerPayoutItemResult payout) {
        return new SellerPayoutData(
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
