package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.valueobject.ShopId;

public interface SellerPayoutReadPort {

    SellerPayoutPage findByShop(
            ShopId shopId,
            int page,
            int size,
            String status
    );
}
