package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.domain.valueobject.ShopId;
import com.taca.paymentwallet.application.port.out.WalletRepositoryPort;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LazyCaptureWalletRepositoryTest {
    @Test
    void provisionsMissingWalletBeforeLocking() {
        WalletRepositoryPort wallets = mock(WalletRepositoryPort.class);
        LazySellerWalletService lazy = mock(LazySellerWalletService.class);
        ShopId shop = new ShopId(UUID.randomUUID());
        when(lazy.ensureIfEligible(shop)).thenReturn(true);
        new LazyCaptureWalletRepository(wallets, lazy).findByShopIdAndCurrencyForUpdate(shop, "VND");
        var order = inOrder(wallets, lazy);
        order.verify(wallets).findByShopIdAndCurrency(shop, "VND");
        order.verify(lazy).ensureIfEligible(shop);
        order.verify(wallets).findByShopIdAndCurrencyForUpdate(shop, "VND");
    }

    @Test
    void doesNotLockOrCreateForIneligibleShop() {
        WalletRepositoryPort wallets = mock(WalletRepositoryPort.class);
        LazySellerWalletService lazy = mock(LazySellerWalletService.class);
        ShopId shop = new ShopId(UUID.randomUUID());
        assertTrue(new LazyCaptureWalletRepository(wallets, lazy)
                .findByShopIdAndCurrencyForUpdate(shop, "VND").isEmpty());
        verify(wallets, never()).findByShopIdAndCurrencyForUpdate(shop, "VND");
    }
}
