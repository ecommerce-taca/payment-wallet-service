package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.valueobject.ShopId;

public interface SellerWalletProvisioningPort {
    void ensureWalletAndAccounts(ShopId shopId);

    boolean hasFinancialHistoryOrAccounts(ShopId shopId);
}
