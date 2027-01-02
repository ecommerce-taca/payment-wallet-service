package com.taca.paymentwallet.integration;

import com.taca.paymentwallet.application.settlement.UnsettledSettlementCandidate;
import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.infrastructure.persistence.adapter.SettlementCandidatePersistenceAdapter;
import com.taca.paymentwallet.infrastructure.persistence.mapper.PersistenceTimeMapper;
import com.taca.paymentwallet.infrastructure.persistence.repository.PaymentAllocationJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Testcontainers(
        disabledWithoutDocker = true
)
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
@TestPropertySource(
        properties = {
                "spring.jpa.hibernate.ddl-auto=validate"
        }
)
class SettlementCandidatePersistenceIntegrationTest {

    private static final UUID SHOP_ID =
            UUID.fromString(
                    "20000000-0000-0000-0000-000000000001"
            );

    private static final UUID WALLET_ID =
            UUID.fromString(
                    "21000000-0000-0000-0000-000000000001"
            );

    private static final UUID FEE_CONFIG_ID =
            UUID.fromString(
                    "10000000-0000-0000-0000-000000000001"
            );

    private static final UUID TAX_CONFIG_ID =
            UUID.fromString(
                    "10000000-0000-0000-0000-000000000002"
            );

    private static final Instant PERIOD_START =
            Instant.parse(
                    "2026-09-01T00:00:00Z"
            );

    private static final Instant PERIOD_END =
            Instant.parse(
                    "2026-09-02T00:00:00Z"
            );

    @Container
    private static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>(
                    "mysql:8.4.0"
            )
                    .withDatabaseName(
                            "payment_wallet_settlement_candidate_test"
                    )
                    .withUsername(
                            "test"
                    )
                    .withPassword(
                            "test"
                    );

    @DynamicPropertySource
    static void configureDatasource(
            DynamicPropertyRegistry registry
    ) {
        registry.add(
                "spring.datasource.url",
                MYSQL::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                MYSQL::getUsername
        );

        registry.add(
                "spring.datasource.password",
                MYSQL::getPassword
        );

        registry.add(
                "spring.flyway.enabled",
                () -> "true"
        );
    }

    @Autowired
    private PaymentAllocationJpaRepository
            paymentAllocationJpaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldReturnOnlyUnsettledAllocationInsidePeriod() {
        UUID eligiblePaymentId =
                UUID.randomUUID();

        UUID eligibleAllocationId =
                UUID.randomUUID();

        UUID settledPaymentId =
                UUID.randomUUID();

        UUID settledAllocationId =
                UUID.randomUUID();

        UUID outsidePaymentId =
                UUID.randomUUID();

        UUID outsideAllocationId =
                UUID.randomUUID();

        insertPayment(
                eligiblePaymentId,
                Instant.parse(
                        "2026-09-01T10:00:00Z"
                )
        );

        insertAllocation(
                eligibleAllocationId,
                eligiblePaymentId,
                Instant.parse(
                        "2026-09-01T10:05:00Z"
                )
        );

        insertPayment(
                settledPaymentId,
                Instant.parse(
                        "2026-09-01T11:00:00Z"
                )
        );

        insertAllocation(
                settledAllocationId,
                settledPaymentId,
                Instant.parse(
                        "2026-09-01T11:05:00Z"
                )
        );

        markAllocationAsSettled(
                settledAllocationId
        );

        insertPayment(
                outsidePaymentId,
                Instant.parse(
                        "2026-09-03T10:00:00Z"
                )
        );

        insertAllocation(
                outsideAllocationId,
                outsidePaymentId,
                Instant.parse(
                        "2026-09-03T10:05:00Z"
                )
        );

        SettlementCandidatePersistenceAdapter adapter =
                new SettlementCandidatePersistenceAdapter(
                        paymentAllocationJpaRepository
                );

        List<UnsettledSettlementCandidate> candidates =
                adapter.findUnsettledCandidates(
                        PERIOD_START,
                        PERIOD_END
                );

        assertThat(
                candidates
        ).hasSize(
                1
        );

        UnsettledSettlementCandidate candidate = candidates.getFirst();

        assertThat(
                candidate.paymentAllocationId()
                        .value()
        ).isEqualTo(
                eligibleAllocationId
        );

        assertThat(
                candidate.shopId()
                        .value()
        ).isEqualTo(
                SHOP_ID
        );

        assertThat(
                candidate.walletId()
                        .value()
        ).isEqualTo(
                WALLET_ID
        );

        assertThat(
                candidate.grossAmount()
        ).isEqualTo(
                Money.vnd(
                        100_000
                )
        );

        assertThat(
                candidate.commissionAmount()
        ).isEqualTo(
                Money.vnd(
                        7_000
                )
        );

        assertThat(
                candidate.taxAmount()
        ).isEqualTo(
                Money.vnd(
                        3_000
                )
        );

        assertThat(
                candidate.sellerNetAmount()
        ).isEqualTo(
                Money.vnd(
                        90_000
                )
        );

        assertThat(
                candidate.allocationCreatedAt()
        ).isEqualTo(
                Instant.parse(
                        "2026-09-01T10:05:00Z"
                )
        );
    }

    @Test
    void shouldHoldPendingRefundsAndAllowFailedOrSucceededRemainder() {
        UUID heldOrderPay = UUID.randomUUID();
        UUID heldOrderId = UUID.randomUUID();
        UUID heldOrderAlloc = UUID.randomUUID();
        UUID siblingOrderAlloc = UUID.randomUUID();
        insertPayment(heldOrderPay, Instant.parse("2026-09-01T09:00:00Z"));
        insertAllocationWithOrder(heldOrderAlloc, heldOrderPay, heldOrderId, Instant.parse("2026-09-01T09:05:00Z"));
        insertAllocationWithOrder(siblingOrderAlloc, heldOrderPay, UUID.randomUUID(), Instant.parse("2026-09-01T09:06:00Z"));
        insertRefund(heldOrderPay, heldOrderId, "REQUESTED", 100_000);

        UUID heldPayLevel = UUID.randomUUID();
        UUID heldPayAlloc = UUID.randomUUID();
        insertPayment(heldPayLevel, Instant.parse("2026-09-01T09:10:00Z"));
        insertAllocationWithOrder(heldPayAlloc, heldPayLevel, UUID.randomUUID(), Instant.parse("2026-09-01T09:15:00Z"));
        insertRefund(heldPayLevel, null, "PROCESSING", 50_000);

        UUID failedRefPay = UUID.randomUUID();
        UUID failedRefAlloc = UUID.randomUUID();
        insertPayment(failedRefPay, Instant.parse("2026-09-01T09:20:00Z"));
        insertAllocationWithOrder(failedRefAlloc, failedRefPay, UUID.randomUUID(), Instant.parse("2026-09-01T09:25:00Z"));
        insertRefund(failedRefPay, null, "FAILED", 100_000);

        UUID partialSuccessPay = UUID.randomUUID();
        UUID partialSuccessAlloc = UUID.randomUUID();
        insertPayment(partialSuccessPay, Instant.parse("2026-09-01T09:30:00Z"));
        insertAllocationWithOrder(partialSuccessAlloc, partialSuccessPay, UUID.randomUUID(), Instant.parse("2026-09-01T09:35:00Z"));
        UUID okRefundId = insertRefund(partialSuccessPay, null, "SUCCESS", 40_000);
        jdbcTemplate.update("""
                INSERT INTO refund_allocations
                (id, refund_id, payment_allocation_id, gross_amount, commission_reversal, tax_reversal, seller_reversal, created_at)
                VALUES (UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), 40000, 2800, 1200, 36000, ?)
                """, UUID.randomUUID().toString(), okRefundId.toString(), partialSuccessAlloc.toString(),
                PersistenceTimeMapper.toLocalDateTime(Instant.parse("2026-09-01T09:40:00Z")));

        SettlementCandidatePersistenceAdapter adapter =
                new SettlementCandidatePersistenceAdapter(paymentAllocationJpaRepository);
        List<UnsettledSettlementCandidate> candidates =
                adapter.findUnsettledCandidates(PERIOD_START, PERIOD_END);

        List<UUID> returnedIds = candidates.stream().map(c -> c.paymentAllocationId().value()).toList();
        assertThat(returnedIds).contains(siblingOrderAlloc, failedRefAlloc, partialSuccessAlloc);
        assertThat(returnedIds).doesNotContain(heldOrderAlloc, heldPayAlloc);

        UnsettledSettlementCandidate partial = candidates.stream()
                .filter(c -> c.paymentAllocationId().value().equals(partialSuccessAlloc))
                .findFirst().orElseThrow();
        assertThat(partial.grossAmount()).isEqualTo(Money.vnd(60_000));
        assertThat(partial.sellerNetAmount()).isEqualTo(Money.vnd(54_000));
    }

    private void insertAllocationWithOrder(UUID allocationId, UUID paymentId, UUID orderId, Instant createdAt) {
        jdbcTemplate.update("""
                INSERT INTO payment_allocations (
                    id, payment_id, order_id, shop_id, wallet_id,
                    gross_amount, commission_amount, tax_amount, seller_net_amount,
                    currency, fee_config_id, tax_config_id, created_at
                )
                VALUES (
                    UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?), UUID_TO_BIN(?),
                    100000, 7000, 3000, 90000, 'VND', UUID_TO_BIN(?), UUID_TO_BIN(?), ?
                )
                """, allocationId.toString(), paymentId.toString(), orderId.toString(),
                SHOP_ID.toString(), WALLET_ID.toString(), FEE_CONFIG_ID.toString(), TAX_CONFIG_ID.toString(),
                PersistenceTimeMapper.toLocalDateTime(createdAt));
    }

    private UUID insertRefund(UUID paymentId, UUID orderId, String status, long amount) {
        UUID refundId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO refunds (
                    id, payment_id, order_id, amount, currency, reason, status,
                    idempotency_key, version, created_at, updated_at
                )
                VALUES (
                    UUID_TO_BIN(?), UUID_TO_BIN(?),
                    """ + (orderId == null ? "NULL" : "UUID_TO_BIN(?)") + """
                    , ?, 'VND', 'Test refund', ?, ?, 0, NOW(6), NOW(6)
                )
                """, orderId == null
                ? new Object[] { refundId.toString(), paymentId.toString(), amount, status, "ref-" + refundId }
                : new Object[] { refundId.toString(), paymentId.toString(), orderId.toString(), amount, status, "ref-" + refundId });
        return refundId;
    }

    private void insertPayment(
            UUID paymentId,
            Instant createdAt
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO payments (
                    id,
                    checkout_group_id,
                    buyer_user_id,
                    method,
                    amount,
                    currency,
                    status,
                    captured_amount,
                    refunded_amount,
                    failure_code,
                    expires_at,
                    paid_at,
                    version,
                    created_at,
                    updated_at
                )
                VALUES (
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    'VNPAY',
                    100000,
                    'VND',
                    'SUCCESS',
                    100000,
                    0,
                    NULL,
                    NULL,
                    ?,
                    0,
                    ?,
                    ?
                )
                """,
                paymentId.toString(),
                UUID.randomUUID()
                        .toString(),
                UUID.randomUUID()
                        .toString(),
                PersistenceTimeMapper.toLocalDateTime(
                        createdAt
                ),
                Timestamp.from(
                        createdAt
                ),
                Timestamp.from(
                        createdAt
                )
        );
    }

    private void insertAllocation(
            UUID allocationId,
            UUID paymentId,
            Instant createdAt
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO payment_allocations (
                    id,
                    payment_id,
                    order_id,
                    shop_id,
                    wallet_id,
                    gross_amount,
                    commission_amount,
                    tax_amount,
                    seller_net_amount,
                    currency,
                    fee_config_id,
                    tax_config_id,
                    created_at
                )
                VALUES (
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    100000,
                    7000,
                    3000,
                    90000,
                    'VND',
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    ?
                )
                """,
                allocationId.toString(),
                paymentId.toString(),
                UUID.randomUUID()
                        .toString(),
                SHOP_ID.toString(),
                WALLET_ID.toString(),
                FEE_CONFIG_ID.toString(),
                TAX_CONFIG_ID.toString(),
                PersistenceTimeMapper.toLocalDateTime(
                        createdAt
                )
        );
    }

    private void markAllocationAsSettled(
            UUID paymentAllocationId
    ) {
        UUID batchId =
                UUID.randomUUID();

        UUID itemId =
                UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO settlement_batches (
                    id,
                    period_start,
                    period_end,
                    status,
                    shop_count,
                    total_gross,
                    total_commission,
                    total_tax,
                    total_net,
                    total_released,
                    total_held,
                    created_at,
                    closed_at,
                    last_error
                )
                VALUES (
                    UUID_TO_BIN(?),
                    ?,
                    ?,
                    'COMPLETED',
                    1,
                    100000,
                    7000,
                    3000,
                    90000,
                    90000,
                    0,
                    ?,
                    ?,
                    NULL
                )
                """,
                batchId.toString(),
                PersistenceTimeMapper.toLocalDateTime(
                        PERIOD_START
                ),
                Timestamp.from(
                        PERIOD_END
                ),
                Timestamp.from(
                        PERIOD_END
                ),
                Timestamp.from(
                        PERIOD_END
                )
        );

        jdbcTemplate.update(
                """
                INSERT INTO settlement_batch_items (
                    id,
                    batch_id,
                    shop_id,
                    wallet_id,
                    gross,
                    commission,
                    tax,
                    net,
                    released_amount,
                    held_amount,
                    status,
                    posting_id,
                    created_at
                )
                VALUES (
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    100000,
                    7000,
                    3000,
                    90000,
                    90000,
                    0,
                    'COMPLETED',
                    NULL,
                    ?
                )
                """,
                itemId.toString(),
                batchId.toString(),
                SHOP_ID.toString(),
                WALLET_ID.toString(),
                Timestamp.from(
                        PERIOD_END
                )
        );

        jdbcTemplate.update(
                """
                INSERT INTO settlement_lines (
                    id,
                    settlement_batch_item_id,
                    payment_allocation_id,
                    released_amount,
                    created_at
                )
                VALUES (
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    UUID_TO_BIN(?),
                    90000,
                    ?
                )
                """,
                UUID.randomUUID()
                        .toString(),
                itemId.toString(),
                paymentAllocationId.toString(),
                Timestamp.from(
                        PERIOD_END
                )
        );
    }
}