package com.taca.paymentwallet.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

class ExpireVnpayPaymentsServiceTest {
    @Test void expiryUpdatesAttemptPaymentAndOutboxInOneTransaction() {
        Instant now = Instant.parse("2026-12-14T10:00:00Z");
        PaymentId id = new PaymentId(UUID.randomUUID());
        var attempt = PaymentAttempt.create(new PaymentAttemptId(UUID.randomUUID()), id, "VNPAY",
                "provider-ref", "request-hash", null, now.minusSeconds(30));
        var payment = Payment.create(id, new CheckoutGroupId(UUID.randomUUID()),
                new BuyerUserId(UUID.randomUUID()), PaymentMethod.VNPAY, Money.vnd(1000),
                List.of(new PaymentOrder(new OrderId(UUID.randomUUID()), new ShopId(UUID.randomUUID()),
                        Money.vnd(1000))), now.minusSeconds(30));
        payment.clearDomainEvents();
        var attempts = mock(PaymentAttemptRepositoryPort.class);
        var payments = mock(PaymentRepositoryPort.class);
        var outbox = mock(OutboxPort.class);
        var clock = mock(ClockPort.class);
        when(clock.now()).thenReturn(now);
        when(attempts.findExpiredPending("VNPAY", now)).thenReturn(List.of(attempt));
        when(attempts.findByProviderAndProviderTransactionRef("VNPAY", "provider-ref"))
                .thenReturn(Optional.of(attempt));
        when(payments.findByIdForUpdate(id)).thenReturn(Optional.of(payment));
        TransactionPort tx = new TransactionPort() {
            @Override public <T> T execute(Supplier<T> action) { return action.get(); }
        };

        new ExpireVnpayPaymentsService(attempts, payments, outbox, clock, tx).expire();

        assertEquals(PaymentStatus.EXPIRED, payment.status());
        assertEquals(PaymentAttemptStatus.EXPIRED, attempt.status());
        verify(attempts).save(attempt);
        verify(payments).save(payment);
        verify(outbox).saveAll(any());
    }
}
