package com.taca.paymentwallet.domain.payment;

import com.taca.paymentwallet.domain.event.DomainEvent;
import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.domain.valueobject.OrderId;
import com.taca.paymentwallet.domain.valueobject.PaymentId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record CodOrderCapturedEvent(UUID eventId, Instant occurredAt, PaymentId paymentId,
                                    OrderId orderId, Money capturedAmount) implements DomainEvent {
    public CodOrderCapturedEvent {
        Objects.requireNonNull(eventId);
        Objects.requireNonNull(occurredAt);
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(orderId);
        Objects.requireNonNull(capturedAmount);
    }

    public static CodOrderCapturedEvent now(PaymentId paymentId, OrderId orderId, Money amount,
                                            Instant occurredAt) {
        return new CodOrderCapturedEvent(UUID.randomUUID(), occurredAt, paymentId, orderId, amount);
    }

    @Override public String aggregateId() { return paymentId.value().toString(); }
    @Override public String eventType() { return "payment.cod_order_captured"; }
}
