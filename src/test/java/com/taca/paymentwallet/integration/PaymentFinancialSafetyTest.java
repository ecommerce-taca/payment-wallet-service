package com.taca.paymentwallet.integration;

import com.taca.paymentwallet.application.command.CreatePaymentCommand;
import com.taca.paymentwallet.application.command.CreatePaymentOrderCommand;
import com.taca.paymentwallet.application.command.ProcessVnpayWebhookCommand;
import com.taca.paymentwallet.application.exception.PaymentAmountMismatchException;
import com.taca.paymentwallet.application.fee.PaymentFeePolicy;
import com.taca.paymentwallet.application.gateway.vnpay.CreateVnpayPaymentUrlRequest;
import com.taca.paymentwallet.application.paymentevent.PaymentProviderEvent;
import com.taca.paymentwallet.application.port.in.*;
import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.application.result.WebhookProcessingAction;
import com.taca.paymentwallet.application.security.InternalCallerPolicy;
import com.taca.paymentwallet.application.service.CreatePaymentService;
import com.taca.paymentwallet.application.service.ProcessVnpayWebhookService;
import com.taca.paymentwallet.application.service.VoidCodPaymentService;
import com.taca.paymentwallet.domain.finance.AllocationCalculator;
import com.taca.paymentwallet.domain.payment.Payment;
import com.taca.paymentwallet.domain.payment.PaymentAttempt;
import com.taca.paymentwallet.domain.payment.PaymentMethod;
import com.taca.paymentwallet.domain.payment.PaymentOrder;
import com.taca.paymentwallet.domain.valueobject.*;
import com.taca.paymentwallet.domain.wallet.*;
import com.taca.paymentwallet.infrastructure.vnpay.VnpayConfigurationValidator;
import com.taca.paymentwallet.infrastructure.vnpay.VnpayGatewayAdapter;
import com.taca.paymentwallet.infrastructure.vnpay.VnpayProperties;
import com.taca.paymentwallet.infrastructure.vnpay.VnpaySigner;
import com.taca.paymentwallet.presentation.rest.payment.PaymentController;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "app.kafka.listeners.enabled=false",
        "app.kafka.health.enabled=false",
        "app.kafka.topic-admin.enabled=false",
        "spring.kafka.admin.auto-create=false",
        "app.outbox.publisher.enabled=false",
        "app.kafka.provisioning.enabled=false"
})
@Testcontainers(disabledWithoutDocker = true)
class PaymentFinancialSafetyTest {
    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("payment_wallet_b31c_test")
            .withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired PaymentProviderEventPort providerEventPort;
    @Autowired TransactionPort transactionPort;

    // ===== B3-09: Deterministic wallet lock ordering =====

    @Test
    void vnpayWebhookLocksWalletsInAscendingShopIdOrder() {
        ShopId shopLow = new ShopId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        ShopId shopHigh = new ShopId(UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"));
        Payment payment = Payment.create(
                new PaymentId(UUID.randomUUID()),
                new CheckoutGroupId(UUID.randomUUID()),
                new BuyerUserId(UUID.randomUUID()),
                PaymentMethod.VNPAY,
                Money.vnd(200_000),
                List.of(
                        new PaymentOrder(new OrderId(UUID.randomUUID()), shopHigh, Money.vnd(90_000), Money.vnd(10_000)),
                        new PaymentOrder(new OrderId(UUID.randomUUID()), shopLow, Money.vnd(90_000), Money.vnd(10_000))
                ),
                Instant.now().plusSeconds(900)
        );
        PaymentAttempt attempt = PaymentAttempt.create(
                new PaymentAttemptId(UUID.randomUUID()), payment.id(), "VNPAY", "txn-lock-order",
                "a".repeat(64), "b".repeat(64), Instant.now().plusSeconds(900));

        PaymentRepositoryPort paymentRepo = mock(PaymentRepositoryPort.class);
        PaymentAttemptRepositoryPort attemptRepo = mock(PaymentAttemptRepositoryPort.class);
        PaymentProviderEventPort eventRepo = mock(PaymentProviderEventPort.class);
        PaymentAllocationRepositoryPort allocRepo = mock(PaymentAllocationRepositoryPort.class);
        WalletRepositoryPort walletRepo = mock(WalletRepositoryPort.class);
        LedgerPostingRepositoryPort ledgerRepo = mock(LedgerPostingRepositoryPort.class);
        LedgerAccountLookupPort accountLookup = mock(LedgerAccountLookupPort.class);
        FeePolicyPort feePolicy = mock(FeePolicyPort.class);
        VnpayWebhookVerifierPort verifier = mock(VnpayWebhookVerifierPort.class);
        IdGeneratorPort ids = mock(IdGeneratorPort.class);
        ClockPort clock = mock(ClockPort.class);
        OutboxPort outbox = mock(OutboxPort.class);
        BusinessMetricsPort metrics = mock(BusinessMetricsPort.class);

        when(attemptRepo.findByProviderAndProviderTransactionRef("VNPAY", "txn-lock-order")).thenReturn(Optional.of(attempt));
        when(eventRepo.recordIfAbsent(any())).thenReturn(true);
        when(paymentRepo.findByIdForUpdate(payment.id())).thenReturn(Optional.of(payment));
        when(clock.now()).thenReturn(Instant.parse("2026-12-01T10:00:00Z"));
        when(feePolicy.currentPaymentFeePolicy()).thenReturn(new PaymentFeePolicy(
                new FeeConfigId(UUID.randomUUID()), new TaxConfigId(UUID.randomUUID()),
                RateBps.of(700), RateBps.of(300)));
        when(ids.nextPaymentAllocationId()).thenAnswer(inv -> new PaymentAllocationId(UUID.randomUUID()));
        when(ids.nextLedgerPostingId()).thenReturn(new LedgerPostingId(UUID.randomUUID()));
        when(accountLookup.vnpayClearingAccount()).thenReturn(new LedgerAccountId(UUID.randomUUID()));
        when(accountLookup.platformCommissionAccount()).thenReturn(new LedgerAccountId(UUID.randomUUID()));
        when(accountLookup.taxPayableAccount()).thenReturn(new LedgerAccountId(UUID.randomUUID()));
        when(accountLookup.shipmentPayableAccount()).thenReturn(new LedgerAccountId(UUID.randomUUID()));
        when(accountLookup.sellerPendingAccountsFor(anyList())).thenReturn(Map.of(
                shopLow, new LedgerAccountId(UUID.randomUUID()),
                shopHigh, new LedgerAccountId(UUID.randomUUID())));

        List<UUID> lockedOrder = new ArrayList<>();
        when(walletRepo.findByShopIdAndCurrencyForUpdate(any(), eq("VND"))).thenAnswer(inv -> {
            ShopId s = inv.getArgument(0);
            lockedOrder.add(s.value());
            return Optional.of(Wallet.create(new WalletId(UUID.randomUUID()), s));
        });

        ProcessVnpayWebhookService service = new ProcessVnpayWebhookService(
                paymentRepo, attemptRepo, eventRepo, allocRepo, walletRepo, ledgerRepo, accountLookup,
                feePolicy, verifier, ids, clock, outbox, directTx(), new AllocationCalculator(),
                new LedgerPostingFactory(), metrics);

        var res = service.execute(new ProcessVnpayWebhookCommand(
                "evt-lock-1", "txn-lock-order", "00", "00", 200_000, "VND", "c".repeat(64),
                Map.of("vnp_TxnRef", "txn-lock-order", "vnp_TmnCode", "TESTCODE")));
        assertEquals(WebhookProcessingAction.APPLIED, res.action());
        assertEquals(List.of(shopLow.value(), shopHigh.value()), lockedOrder);
    }

    // ===== B3-09: Independent mismatch audit survives rollback & double charge flagged =====

    @Test
    void amountMismatchPersistsAuditInNewTransactionAndDeduplicatesRetries() {
        UUID paymentId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments (id, checkout_group_id, buyer_user_id, method, amount, currency, status)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', 100000, 'VND', 'PENDING')
                """, paymentId.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        Payment payment = Payment.create(
                new PaymentId(paymentId), new CheckoutGroupId(UUID.randomUUID()), new BuyerUserId(UUID.randomUUID()),
                PaymentMethod.VNPAY, Money.vnd(100_000),
                List.of(new PaymentOrder(new OrderId(UUID.randomUUID()), new ShopId(UUID.randomUUID()),
                        Money.vnd(90_000), Money.vnd(10_000))),
                Instant.now().plusSeconds(900));
        PaymentAttempt attempt = PaymentAttempt.create(
                new PaymentAttemptId(UUID.randomUUID()), payment.id(), "VNPAY", "txn-mismatch",
                "a".repeat(64), "b".repeat(64), Instant.now().plusSeconds(900));

        PaymentRepositoryPort paymentRepo = mock(PaymentRepositoryPort.class);
        PaymentAttemptRepositoryPort attemptRepo = mock(PaymentAttemptRepositoryPort.class);
        when(attemptRepo.findByProviderAndProviderTransactionRef("VNPAY", "txn-mismatch")).thenReturn(Optional.of(attempt));
        when(paymentRepo.findByIdForUpdate(payment.id())).thenReturn(Optional.of(payment));
        when(paymentRepo.findById(payment.id())).thenReturn(Optional.of(payment));

        ProcessVnpayWebhookService service = new ProcessVnpayWebhookService(
                paymentRepo, attemptRepo, providerEventPort, mock(PaymentAllocationRepositoryPort.class),
                mock(WalletRepositoryPort.class), mock(LedgerPostingRepositoryPort.class),
                mock(LedgerAccountLookupPort.class), mock(FeePolicyPort.class), mock(VnpayWebhookVerifierPort.class),
                mock(IdGeneratorPort.class), () -> Instant.parse("2026-12-01T10:00:00Z"),
                mock(OutboxPort.class), transactionPort, new AllocationCalculator(), new LedgerPostingFactory(),
                mock(BusinessMetricsPort.class));

        ProcessVnpayWebhookCommand cmd = new ProcessVnpayWebhookCommand(
                "evt-mismatch-1", "txn-mismatch", "00", "00", 50_000, "VND", "d".repeat(64),
                Map.of("vnp_TxnRef", "txn-mismatch", "vnp_TmnCode", "TESTCODE"));
        assertThrows(PaymentAmountMismatchException.class, () -> service.execute(cmd));
        var replay = service.execute(cmd);
        assertEquals(WebhookProcessingAction.DUPLICATE, replay.action());
        verify(paymentRepo, never()).save(any());

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payment_events WHERE provider='VNPAY' AND provider_event_id='evt-mismatch-1'",
                Integer.class);
        assertEquals(1, count);
        String status = jdbc.queryForObject(
                "SELECT status FROM payment_events WHERE provider='VNPAY' AND provider_event_id='evt-mismatch-1'",
                String.class);
        String failureCode = jdbc.queryForObject(
                "SELECT failure_code FROM payment_events WHERE provider='VNPAY' AND provider_event_id='evt-mismatch-1'",
                String.class);
        assertEquals("FAILED", status);
        assertEquals("AMOUNT_MISMATCH", failureCode);
    }

    @Test
    void secondSuccessWithNewEventIdIsFlaggedAsPossibleDoubleCharge() {
        Payment payment = Payment.create(
                new PaymentId(UUID.randomUUID()), new CheckoutGroupId(UUID.randomUUID()), new BuyerUserId(UUID.randomUUID()),
                PaymentMethod.VNPAY, Money.vnd(100_000),
                List.of(new PaymentOrder(new OrderId(UUID.randomUUID()), new ShopId(UUID.randomUUID()),
                        Money.vnd(90_000), Money.vnd(10_000))),
                Instant.now().plusSeconds(900));
        payment.markSucceeded(Instant.parse("2026-12-01T09:00:00Z"));
        PaymentAttempt attempt = PaymentAttempt.create(
                new PaymentAttemptId(UUID.randomUUID()), payment.id(), "VNPAY", "txn-dbl",
                "a".repeat(64), "b".repeat(64), Instant.now().plusSeconds(900));

        PaymentRepositoryPort paymentRepo = mock(PaymentRepositoryPort.class);
        PaymentAttemptRepositoryPort attemptRepo = mock(PaymentAttemptRepositoryPort.class);
        PaymentProviderEventPort eventRepo = mock(PaymentProviderEventPort.class);
        WalletRepositoryPort walletRepo = mock(WalletRepositoryPort.class);
        when(attemptRepo.findByProviderAndProviderTransactionRef("VNPAY", "txn-dbl")).thenReturn(Optional.of(attempt));
        when(eventRepo.recordIfAbsent(any())).thenReturn(true);
        when(paymentRepo.findByIdForUpdate(payment.id())).thenReturn(Optional.of(payment));

        ProcessVnpayWebhookService service = new ProcessVnpayWebhookService(
                paymentRepo, attemptRepo, eventRepo, mock(PaymentAllocationRepositoryPort.class), walletRepo,
                mock(LedgerPostingRepositoryPort.class), mock(LedgerAccountLookupPort.class), mock(FeePolicyPort.class),
                mock(VnpayWebhookVerifierPort.class), mock(IdGeneratorPort.class),
                () -> Instant.parse("2026-12-01T10:00:00Z"), mock(OutboxPort.class), directTx(),
                new AllocationCalculator(), new LedgerPostingFactory(), mock(BusinessMetricsPort.class));

        var res = service.execute(new ProcessVnpayWebhookCommand(
                "evt-dbl-2", "txn-dbl", "00", "00", 100_000, "VND", "e".repeat(64),
                Map.of("vnp_TxnRef", "txn-dbl", "vnp_TmnCode", "TESTCODE")));
        assertEquals(WebhookProcessingAction.DUPLICATE, res.action());
        verify(eventRepo).markIgnored("VNPAY", "evt-dbl-2", "POSSIBLE_DOUBLE_CHARGE");
        verifyNoInteractions(walletRepo);
    }

    // ===== B3-09 / B3-21: LedgerPosting currency & overflow =====

    @Test
    void ledgerPostingRejectsMixedCurrencyAndLongOverflow() {
        LedgerAccountId a1 = new LedgerAccountId(UUID.randomUUID());
        LedgerAccountId a2 = new LedgerAccountId(UUID.randomUUID());
        assertThrows(IllegalArgumentException.class, () -> new LedgerPosting(
                new LedgerPostingId(UUID.randomUUID()), "PAYMENT_CAPTURE", "k1", "PAYMENT", "r1",
                List.of(
                        LedgerEntry.debit(a1, Money.vnd(100)),
                        LedgerEntry.credit(a2, new Money(100, "USD")))));

        LedgerAccountId a3 = new LedgerAccountId(UUID.randomUUID());
        assertThrows(ArithmeticException.class, () -> new LedgerPosting(
                new LedgerPostingId(UUID.randomUUID()), "PAYMENT_CAPTURE", "k2", "PAYMENT", "r2",
                List.of(
                        LedgerEntry.debit(a1, Money.vnd(Long.MAX_VALUE)),
                        LedgerEntry.debit(a2, Money.vnd(10)),
                        LedgerEntry.credit(a3, Money.vnd(Long.MAX_VALUE)))));
    }

    // ===== B3-21: VNPAY overflow, currency & duplicate order_id =====

    @Test
    void createPaymentCommandAndGatewayRejectDuplicateOrderOverflowAndBadCurrency() {
        UUID dupOrder = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new CreatePaymentCommand(
                UUID.randomUUID(), UUID.randomUUID(), "VNPAY", 200_000, "VND", "key-dup",
                List.of(
                        new CreatePaymentOrderCommand(dupOrder, UUID.randomUUID(), 100_000, 10_000),
                        new CreatePaymentOrderCommand(dupOrder, UUID.randomUUID(), 100_000, 10_000)),
                "127.0.0.1"));

        assertThrows(ArithmeticException.class, () -> new CreatePaymentCommand(
                UUID.randomUUID(), UUID.randomUUID(), "VNPAY", Long.MAX_VALUE, "VND", "key-ovf",
                List.of(
                        new CreatePaymentOrderCommand(UUID.randomUUID(), UUID.randomUUID(), Long.MAX_VALUE, 0),
                        new CreatePaymentOrderCommand(UUID.randomUUID(), UUID.randomUUID(), 10, 0)),
                "127.0.0.1"));

        VnpayGatewayAdapter gateway = new VnpayGatewayAdapter(
                new VnpayProperties("TESTCODE", "secret", "https://sandbox.vnpayment.vn/pay", "https://taca.test/return"),
                new VnpaySigner(), () -> Instant.parse("2026-12-01T10:00:00Z"), new VnpayConfigurationValidator());
        assertThrows(ArithmeticException.class, () -> gateway.createPaymentUrl(
                new CreateVnpayPaymentUrlRequest(new PaymentId(UUID.randomUUID()), new CheckoutGroupId(UUID.randomUUID()),
                        Money.vnd(Long.MAX_VALUE), Instant.parse("2026-12-01T10:15:00Z"), "127.0.0.1")));
        assertThrows(IllegalArgumentException.class, () -> gateway.createPaymentUrl(
                new CreateVnpayPaymentUrlRequest(new PaymentId(UUID.randomUUID()), new CheckoutGroupId(UUID.randomUUID()),
                        new Money(100_000, "USD"), Instant.parse("2026-12-01T10:15:00Z"), "127.0.0.1")));

        PaymentController controller = new PaymentController(
                mock(CreatePaymentUseCase.class), mock(ProcessVnpayWebhookUseCase.class),
                mock(InternalCallerPolicy.class), mock(GetPaymentUseCase.class),
                mock(RequestRefundUseCase.class), mock(RefundRepositoryPort.class),
                mock(VoidCodPaymentService.class));
        var badCurr = controller.processVnpayIpnGet(Map.of(
                "vnp_TxnRef", "ref1", "vnp_ResponseCode", "00", "vnp_Amount", "10000000", "vnp_CurrCode", "USD"));
        assertEquals("99", badCurr.getBody().get("RspCode"));
        var badAmt = controller.processVnpayIpnGet(Map.of(
                "vnp_TxnRef", "ref1", "vnp_ResponseCode", "00", "vnp_Amount", "999999999999999999999999"));
        assertEquals("04", badAmt.getBody().get("RspCode"));
    }

    @Test
    void databaseUniqueConstraintBlocksDuplicateOrderIdAcrossDifferentPayments() {
        UUID orderId = UUID.randomUUID();
        UUID pay1 = UUID.randomUUID();
        UUID pay2 = UUID.randomUUID();
        UUID shopId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payments (id, checkout_group_id, buyer_user_id, method, amount, currency, status)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', 100000, 'VND', 'PENDING')
                """, pay1.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        jdbc.update("""
                INSERT INTO payments (id, checkout_group_id, buyer_user_id, method, amount, currency, status)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 'VNPAY', 100000, 'VND', 'PENDING')
                """, pay2.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        jdbc.update("""
                INSERT INTO payment_orders (id, payment_id, order_id, shop_id, amount, merchandise_amount, shipping_fee, currency)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 100000, 100000, 0, 'VND')
                """, UUID.randomUUID().toString(), pay1.toString(), orderId.toString(), shopId.toString());

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO payment_orders (id, payment_id, order_id, shop_id, amount, merchandise_amount, shipping_fee, currency)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 100000, 100000, 0, 'VND')
                """, UUID.randomUUID().toString(), pay2.toString(), orderId.toString(), shopId.toString()));
    }

    private TransactionPort directTx() {
        return new TransactionPort() {
            @Override
            public <T> T execute(java.util.function.Supplier<T> action) {
                return action.get();
            }
        };
    }
}
