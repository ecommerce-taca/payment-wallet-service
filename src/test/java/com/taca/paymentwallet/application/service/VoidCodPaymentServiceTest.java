package com.taca.paymentwallet.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.domain.payment.*;
import com.taca.paymentwallet.domain.valueobject.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class VoidCodPaymentServiceTest {
    @Test void voidingOneCodChildPreservesSiblingAndReplays() {
        PaymentId id = new PaymentId(UUID.randomUUID());
        OrderId cancelled = new OrderId(UUID.randomUUID());
        OrderId active = new OrderId(UUID.randomUUID());
        var payment = Payment.create(id, new CheckoutGroupId(UUID.randomUUID()),
                new BuyerUserId(UUID.randomUUID()), PaymentMethod.COD, Money.vnd(3000), List.of(
                        new PaymentOrder(cancelled, new ShopId(UUID.randomUUID()), Money.vnd(1000)),
                        new PaymentOrder(active, new ShopId(UUID.randomUUID()), Money.vnd(2000))), null);
        payment.clearDomainEvents();
        var payments = mock(PaymentRepositoryPort.class);
        var outbox = mock(OutboxPort.class);
        var clock = mock(ClockPort.class);
        when(clock.now()).thenReturn(Instant.parse("2026-12-14T00:00:00Z"));
        when(payments.findByIdForUpdate(id)).thenReturn(Optional.of(payment));
        TransactionPort tx = new TransactionPort() {
            @Override public <T> T execute(Supplier<T> action) { return action.get(); }
        };
        var service = new VoidCodPaymentService(payments, outbox, clock, tx);
        assertEquals("FAILED", service.voidOrder(id.value(), cancelled.value()));
        assertTrue(payment.orders().stream().filter(order -> order.orderId().equals(cancelled)).findFirst().orElseThrow().isCodFailed());
        assertTrue(payment.orders().stream().filter(order -> order.orderId().equals(active)).findFirst().orElseThrow().isCodPending());
        assertEquals(PaymentStatus.PENDING_COD, payment.status());
        assertEquals("FAILED", service.voidOrder(id.value(), cancelled.value()));
        verify(outbox, times(1)).saveAll(any());
    }
    @Test void voidingTwoShopCodGroupFailsEachPendingOrderAndIsIdempotent() {
        PaymentId id = new PaymentId(UUID.randomUUID());
        var payment = Payment.create(id, new CheckoutGroupId(UUID.randomUUID()),
                new BuyerUserId(UUID.randomUUID()), PaymentMethod.COD, Money.vnd(3000), List.of(
                        new PaymentOrder(new OrderId(UUID.randomUUID()), new ShopId(UUID.randomUUID()), Money.vnd(1000)),
                        new PaymentOrder(new OrderId(UUID.randomUUID()), new ShopId(UUID.randomUUID()), Money.vnd(2000))), null);
        payment.clearDomainEvents();
        var payments = mock(PaymentRepositoryPort.class);
        var outbox = mock(OutboxPort.class);
        var clock = mock(ClockPort.class);
        when(clock.now()).thenReturn(Instant.parse("2026-12-14T00:00:00Z"));
        when(payments.findByIdForUpdate(id)).thenReturn(Optional.of(payment));
        TransactionPort tx = new TransactionPort() {
            @Override public <T> T execute(Supplier<T> action) { return action.get(); }
        };
        var service = new VoidCodPaymentService(payments, outbox, clock, tx);

        assertEquals("FAILED", service.voidGroup(id.value()));
        assertEquals(PaymentStatus.FAILED, payment.status());
        assertTrue(payment.orders().stream().allMatch(PaymentOrder::isCodFailed));
        verify(outbox).saveAll(argThat(events -> events.size() == 3
                && events.stream().filter(CodOrderFailedEvent.class::isInstance).count() == 2));
        assertEquals("FAILED", service.voidGroup(id.value()));
        verify(outbox, times(1)).saveAll(any());
    }
}
