package com.taca.paymentwallet.infrastructure.persistence.adapter;

import com.taca.paymentwallet.application.port.out.IdGeneratorPort;
import com.taca.paymentwallet.application.port.out.SellerWalletProvisioningPort;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import com.taca.paymentwallet.domain.wallet.LedgerAccountType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Objects;

@Repository
public class SellerWalletProvisioningAdapter implements SellerWalletProvisioningPort {
    private final JdbcTemplate jdbc;
    private final IdGeneratorPort ids;

    public SellerWalletProvisioningAdapter(JdbcTemplate jdbc, IdGeneratorPort ids) {
        this.jdbc = jdbc;
        this.ids = ids;
    }

    @Override
    public boolean hasFinancialHistoryOrAccounts(ShopId shopId) {
        Integer count = jdbc.queryForObject("""
                SELECT (EXISTS(SELECT 1 FROM payment_allocations WHERE shop_id = UUID_TO_BIN(?))
                     OR EXISTS(SELECT 1 FROM ledger_accounts
                         WHERE owner_type = 'SHOP' AND owner_id = UUID_TO_BIN(?))) AS has_history
                """, Integer.class, shopId.value().toString(), shopId.value().toString());
        return count != null && count != 0;
    }

    @Override
    public void ensureWalletAndAccounts(ShopId shopId) {
        Objects.requireNonNull(shopId);
        // Unique shop/currency and account code/currency keys serialize concurrent provisioning.
        // Existing balances and account statuses are deliberately left unchanged.
        jdbc.update("""
                INSERT INTO wallets (id, shop_id, currency, available_balance, pending_balance, status, version)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), 'VND', 0, 0, 'ACTIVE', 0)
                ON DUPLICATE KEY UPDATE id = id
                """, ids.nextWalletId().value().toString(), shopId.value().toString());
        for (LedgerAccountType type : new LedgerAccountType[]{
                LedgerAccountType.SELLER_PENDING, LedgerAccountType.SELLER_AVAILABLE}) {
            jdbc.update("""
                    INSERT INTO ledger_accounts (id, account_code, account_type, owner_type, owner_id, currency, status)
                    VALUES (UUID_TO_BIN(?), ?, ?, 'SHOP', UUID_TO_BIN(?), 'VND', 'ACTIVE')
                    ON DUPLICATE KEY UPDATE id = id
                    """, ids.nextLedgerAccountId().value().toString(),
                    type.name() + ":" + shopId.value() + ":VND", type.name(), shopId.value().toString());
        }
    }
}
