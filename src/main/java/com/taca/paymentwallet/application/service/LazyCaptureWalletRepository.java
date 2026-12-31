package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.port.out.WalletRepositoryPort;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import com.taca.paymentwallet.domain.valueobject.WalletId;
import com.taca.paymentwallet.domain.wallet.Wallet;

import java.util.Optional;

/** Used only by capture flows. Existing wallets are still locked by the delegate. */
public class LazyCaptureWalletRepository implements WalletRepositoryPort {
    private final WalletRepositoryPort delegate;
    private final LazySellerWalletService lazy;

    public LazyCaptureWalletRepository(WalletRepositoryPort delegate, LazySellerWalletService lazy) {
        this.delegate = delegate;
        this.lazy = lazy;
    }

    @Override
    public Optional<Wallet> findByShopIdAndCurrencyForUpdate(ShopId shopId, String currency) {
        if ("VND".equals(currency) && delegate.findByShopIdAndCurrency(shopId, currency).isEmpty()
                && !lazy.ensureIfEligible(shopId)) {
            return Optional.empty();
        }
        return delegate.findByShopIdAndCurrencyForUpdate(shopId, currency);
    }

    @Override public Optional<Wallet> findById(WalletId id) { return delegate.findById(id); }
    @Override public Optional<Wallet> findByIdForUpdate(WalletId id) { return delegate.findByIdForUpdate(id); }
    @Override public Optional<Wallet> findByShopIdAndCurrency(ShopId id, String currency) {
        return delegate.findByShopIdAndCurrency(id, currency);
    }
    @Override public Wallet save(Wallet wallet) { return delegate.save(wallet); }
}
