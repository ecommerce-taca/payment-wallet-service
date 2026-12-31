package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.valueobject.ShopId;

public interface ShopEligibilityPort {
    boolean isApprovedAndActive(ShopId shopId);
}
