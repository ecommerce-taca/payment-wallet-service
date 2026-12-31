package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.port.out.SellerWalletProvisioningPort;
import com.taca.paymentwallet.application.port.out.TransactionPort;
import com.taca.paymentwallet.domain.valueobject.ShopId;

import java.util.Objects;

public class ProvisionSellerWalletService {
    private final SellerWalletProvisioningPort provisioning;
    private final TransactionPort transactions;

    public ProvisionSellerWalletService(SellerWalletProvisioningPort provisioning, TransactionPort transactions) {
        this.provisioning = Objects.requireNonNull(provisioning);
        this.transactions = Objects.requireNonNull(transactions);
    }

    public void ensure(ShopId shopId) {
        Objects.requireNonNull(shopId, "shopId must not be null");
        transactions.execute(() -> {
            provisioning.ensureWalletAndAccounts(shopId);
            return null;
        });
    }
}
