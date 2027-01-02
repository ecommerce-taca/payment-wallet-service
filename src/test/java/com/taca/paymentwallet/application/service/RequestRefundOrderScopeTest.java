package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.command.RequestRefundCommand;
import com.taca.paymentwallet.application.exception.InvalidPaymentRequestException;
import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.application.result.RequestRefundResult;
import com.taca.paymentwallet.domain.payment.Payment;
import com.taca.paymentwallet.domain.payment.PaymentMethod;
import com.taca.paymentwallet.domain.payment.PaymentOrder;
import com.taca.paymentwallet.domain.refund.Refund;
import com.taca.paymentwallet.domain.refund.RefundLimitExceededException;
import com.taca.paymentwallet.domain.valueobject.*;
import com.taca.paymentwallet.presentation.rest.payment.RequestRefundData;
import com.taca.paymentwallet.presentation.rest.payment.RequestRefundRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RequestRefundOrderScopeTest {

    @Test
    void scopesRefundToTargetOrderAndRejectsForeignOrderOrOrderOverRefund() {
        PaymentId paymentId = new PaymentId(UUID.randomUUID());
        OrderId orderA = new OrderId(UUID.randomUUID());
        OrderId orderB = new OrderId(UUID.randomUUID());
        OrderId foreignOrder = new OrderId(UUID.randomUUID());
        RefundId refundId = new RefundId(UUID.randomUUID());

        Payment payment = Payment.create(
                paymentId,
                new CheckoutGroupId(UUID.randomUUID()),
                new BuyerUserId(UUID.randomUUID()),
                PaymentMethod.VNPAY,
                Money.vnd(300_000),
                List.of(
                        new PaymentOrder(orderA, new ShopId(UUID.randomUUID()), Money.vnd(90_000), Money.vnd(10_000)),
                        new PaymentOrder(orderB, new ShopId(UUID.randomUUID()), Money.vnd(180_000), Money.vnd(20_000))
                ),
                Instant.parse("2026-12-01T10:00:00Z")
        );
        payment.markSucceeded(Instant.parse("2026-12-01T09:30:00Z"));

        PaymentRepositoryPort paymentRepo = mock(PaymentRepositoryPort.class);
        RefundRepositoryPort refundRepo = mock(RefundRepositoryPort.class);
        IdempotencyPort idempotency = mock(IdempotencyPort.class);
        RequestHashPort hasher = mock(RequestHashPort.class);
        IdGeneratorPort ids = mock(IdGeneratorPort.class);
        OutboxPort outbox = mock(OutboxPort.class);
        RequestRefundResultPayloadPort serializer = mock(RequestRefundResultPayloadPort.class);

        when(paymentRepo.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(idempotency.find(any(), anyString())).thenReturn(Optional.empty());
        when(hasher.hash(any(RequestRefundCommand.class))).thenReturn("hash-1");
        when(ids.nextRefundId()).thenReturn(refundId);
        when(refundRepo.sumPendingRefundAmount(paymentId)).thenReturn(Money.vnd(0));
        when(refundRepo.sumPendingRefundAmountForOrder(paymentId, orderB)).thenReturn(Money.vnd(0));
        when(refundRepo.sumSucceededRefundAmountForOrder(paymentId, orderB)).thenReturn(Money.vnd(0));
        when(refundRepo.save(any(Refund.class))).thenAnswer(inv -> inv.getArgument(0));
        when(serializer.serialize(any())).thenReturn("{}");

        TransactionPort tx = new TransactionPort() {
            @Override
            public <T> T execute(Supplier<T> action) {
                return action.get();
            }
        };

        RequestRefundService service = new RequestRefundService(
                paymentRepo, refundRepo, idempotency, hasher, ids, outbox, tx, serializer);

        // 1. Order-scoped refund targeting orderB persists orderB on Refund and result
        RequestRefundResult result = service.execute(new RequestRefundCommand(
                paymentId.value(), 150_000, "VND", "BUYER_REQUEST", "idem-b", orderB.value()));
        assertEquals(orderB.value(), result.orderId());
        ArgumentCaptor<Refund> captor = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepo).save(captor.capture());
        assertEquals(orderB, captor.getValue().orderId());

        // 2. Foreign order_id rejected cleanly
        assertThrows(InvalidPaymentRequestException.class, () -> service.execute(new RequestRefundCommand(
                paymentId.value(), 10_000, "VND", "BUYER_REQUEST", "idem-bad", foreignOrder.value())));

        // 3. Per-order cap rejects refund exceeding orderA even though payment has room via orderB
        when(refundRepo.sumPendingRefundAmountForOrder(paymentId, orderA)).thenReturn(Money.vnd(60_000));
        when(refundRepo.sumSucceededRefundAmountForOrder(paymentId, orderA)).thenReturn(Money.vnd(0));
        assertThrows(RefundLimitExceededException.class, () -> service.execute(new RequestRefundCommand(
                paymentId.value(), 50_000, "VND", "BUYER_REQUEST", "idem-a-over", orderA.value())));
    }

    @Test
    void refundDtosKeepBackwardCompatibilityForOptionalOrderId() {
        ObjectMapper mapper = new ObjectMapper();
        UUID refundId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        RequestRefundRequest legacyReq = new RequestRefundRequest(50_000, "reason");
        assertNull(legacyReq.orderId());

        RequestRefundData legacyData = new RequestRefundData(refundId, paymentId, 50_000, "VND", "REQUESTED");
        String legacyJson = mapper.writeValueAsString(legacyData);
        assertFalse(legacyJson.contains("order_id"));

        RequestRefundData scopedData = new RequestRefundData(refundId, paymentId, orderId, 50_000, "VND", "REQUESTED");
        String scopedJson = mapper.writeValueAsString(scopedData);
        assertTrue(scopedJson.contains(orderId.toString()));
    }
}
