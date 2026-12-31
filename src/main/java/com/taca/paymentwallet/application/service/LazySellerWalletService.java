package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.exception.SellerWalletRecoveryRequiredException;
import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.domain.valueobject.ShopId;

import java.util.Objects;

public class LazySellerWalletService {
    private final ShopEligibilityPort eligibility;
    private final SellerWalletProvisioningPort provisioning;
    private final WalletRepositoryPort wallets;
    private final TransactionPort transactions;

    public LazySellerWalletService(ShopEligibilityPort eligibility, SellerWalletProvisioningPort provisioning,
                                  WalletRepositoryPort wallets, TransactionPort transactions) {
        this.eligibility = Objects.requireNonNull(eligibility);
        this.provisioning = Objects.requireNonNull(provisioning);
        this.wallets = Objects.requireNonNull(wallets);
        this.transactions = Objects.requireNonNull(transactions);
    }

    public boolean ensureIfEligible(ShopId shopId) {
        Objects.requireNonNull(shopId);
        if (!eligibility.isApprovedAndActive(shopId)) {
            return false;
        }
        return transactions.execute(() -> {
            if (wallets.findByShopIdAndCurrency(shopId, "VND").isPresent()) {
                return true;
            }
            // A missing wallet with existing financial records needs manual reconciliation.
            if (provisioning.hasFinancialHistoryOrAccounts(shopId)) {
                throw new SellerWalletRecoveryRequiredException();
            }
            provisioning.ensureWalletAndAccounts(shopId);
            return true;
        });
    }
}
