package com.taca.paymentwallet.domain.payment;

import com.taca.paymentwallet.domain.event.DomainEvent;
import com.taca.paymentwallet.domain.valueobject.OrderId;
import com.taca.paymentwallet.domain.valueobject.PaymentId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record CodOrderFailedEvent(UUID eventId, Instant occurredAt, PaymentId paymentId,
                                  OrderId orderId, String failureCode) implements DomainEvent {
    public CodOrderFailedEvent {
        Objects.requireNonNull(eventId);
        Objects.requireNonNull(occurredAt);
        Objects.requireNonNull(paymentId);
        Objects.requireNonNull(orderId);
        if (failureCode == null || failureCode.isBlank()) throw new IllegalArgumentException("failureCode is required");
    }

    public static CodOrderFailedEvent now(PaymentId paymentId, OrderId orderId, String failureCode,
                                          Instant occurredAt) {
        return new CodOrderFailedEvent(UUID.randomUUID(), occurredAt, paymentId, orderId, failureCode);
    }

    @Override public String aggregateId() { return paymentId.value().toString(); }
    @Override public String eventType() { return "payment.cod_order_failed"; }
}
