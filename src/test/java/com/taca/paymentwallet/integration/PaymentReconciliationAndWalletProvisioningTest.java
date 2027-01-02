package com.taca.paymentwallet.integration;

import com.taca.paymentwallet.application.service.ProvisionSellerWalletService;
import com.taca.paymentwallet.application.service.LazySellerWalletService;
import com.taca.paymentwallet.application.port.out.ShopEligibilityPort;
import com.taca.paymentwallet.application.exception.SellerWalletRecoveryRequiredException;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import com.taca.paymentwallet.infrastructure.persistence.repository.AdminPaymentReconciliationJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "app.kafka.listeners.enabled=false",
        "app.kafka.health.enabled=false",
        "app.kafka.topic-admin.enabled=false",
        "spring.kafka.admin.auto-create=false",
        "app.outbox.publisher.enabled=false",
        "app.kafka.provisioning.enabled=false"
})
@Testcontainers(disabledWithoutDocker = true)
class PaymentReconciliationAndWalletProvisioningTest {
    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("payment_wallet_test")
            .withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired ProvisionSellerWalletService provisioning;
    @Autowired AdminPaymentReconciliationJpaRepository reconciliation;
    @Autowired LazySellerWalletService lazyWallets;
    @MockitoBean ShopEligibilityPort eligibility;

    @Test
    void lazilyCreatesOnlyEligibleWalletsAndBlocksHistoricalRecovery() {
        ShopId shop = new ShopId(UUID.randomUUID());
        assertFalse(lazyWallets.ensureIfEligible(shop));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM wallets WHERE shop_id = UUID_TO_BIN(?)", Integer.class, shop.value().toString()));
        when(eligibility.isApprovedAndActive(shop)).thenReturn(true);
        assertTrue(lazyWallets.ensureIfEligible(shop));
        assertTrue(lazyWallets.ensureIfEligible(shop));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM ledger_accounts WHERE owner_type = 'SHOP' AND owner_id = UUID_TO_BIN(?)
                """, Integer.class, shop.value().toString()));
        jdbc.update("DELETE FROM wallets WHERE shop_id = UUID_TO_BIN(?)", shop.value().toString());
        assertThrows(SellerWalletRecoveryRequiredException.class, () -> lazyWallets.ensureIfEligible(shop));
    }

    @Test
    void createsWalletAndBothAccountsWithoutResettingExistingBalances() {
        UUID shop = UUID.randomUUID();
        provisioning.ensure(new ShopId(shop));
        jdbc.update("UPDATE wallets SET available_balance = 123 WHERE shop_id = UUID_TO_BIN(?)", shop.toString());
        provisioning.ensure(new ShopId(shop));

        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM wallets WHERE shop_id = UUID_TO_BIN(?)", Integer.class, shop.toString()));
        assertEquals(123L, jdbc.queryForObject(
                "SELECT available_balance FROM wallets WHERE shop_id = UUID_TO_BIN(?)", Long.class, shop.toString()));
        assertEquals(2, jdbc.queryForObject("""
                SELECT COUNT(*) FROM ledger_accounts WHERE owner_type = 'SHOP'
                AND owner_id = UUID_TO_BIN(?) AND account_type IN ('SELLER_PENDING', 'SELLER_AVAILABLE')
                """, Integer.class, shop.toString()));
    }

    @Test
    void mapsNativeReconciliationProjectionFromMySql() {
        UUID payment = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments (id, checkout_group_id, buyer_user_id, method, amount, currency, status)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', 10000, 'VND', 'PENDING')
                """, payment.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        jdbc.update("""
                INSERT INTO payment_attempts
                (id, payment_id, provider, provider_transaction_ref, status, request_hash)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', ?, 'PENDING', ?)
                """, UUID.randomUUID().toString(), payment.toString(), payment.toString(), "a".repeat(64));
        var row = reconciliation.findAllForReconciliation().stream()
                .filter(item -> payment.toString().equals(item.getPaymentId())).findFirst().orElseThrow();
        assertEquals("VNPAY", row.getProvider());
        assertEquals("PENDING", row.getProviderStatus());
        assertEquals(10000L, row.getAmount());
    }

    @Test
    void reconciliationIncludesCodWithoutAttemptAndDoesNotDuplicateMultiAttemptVnpay() {
        UUID codPayment = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments (id, checkout_group_id, buyer_user_id, method, amount, currency, status)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 'COD', 55000, 'VND', 'PENDING_COD')
                """, codPayment.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());

        UUID vnpayPayment = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments (id, checkout_group_id, buyer_user_id, method, amount, currency, status)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', 77000, 'VND', 'PENDING')
                """, vnpayPayment.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        jdbc.update("""
                INSERT INTO payment_attempts
                (id, payment_id, provider, provider_transaction_ref, status, request_hash, created_at)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', ?, 'FAILED', ?, '2026-10-01 00:00:00')
                """, UUID.randomUUID().toString(), vnpayPayment.toString(), vnpayPayment + "-1", "b".repeat(64));
        jdbc.update("""
                INSERT INTO payment_attempts
                (id, payment_id, provider, provider_transaction_ref, status, request_hash, created_at)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', ?, 'PENDING', ?, '2026-10-01 00:01:00')
                """, UUID.randomUUID().toString(), vnpayPayment.toString(), vnpayPayment + "-2", "c".repeat(64));

        var all = reconciliation.findAllForReconciliation();
        var codRows = all.stream().filter(r -> codPayment.toString().equals(r.getPaymentId())).toList();
        assertEquals(1, codRows.size());
        assertEquals("COD", codRows.getFirst().getProvider());
        assertNull(codRows.getFirst().getProviderStatus());
        assertEquals(55000L, codRows.getFirst().getAmount());

        var vnpayRows = all.stream().filter(r -> vnpayPayment.toString().equals(r.getPaymentId())).toList();
        assertEquals(1, vnpayRows.size());
        assertEquals("PENDING", vnpayRows.getFirst().getProviderStatus());
    }
}
