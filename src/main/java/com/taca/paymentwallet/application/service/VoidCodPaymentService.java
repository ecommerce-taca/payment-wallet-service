package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.exception.PaymentNotFoundException;
import com.taca.paymentwallet.application.port.out.ClockPort;
import com.taca.paymentwallet.application.port.out.OutboxPort;
import com.taca.paymentwallet.application.port.out.PaymentRepositoryPort;
import com.taca.paymentwallet.application.port.out.TransactionPort;
import com.taca.paymentwallet.domain.payment.InvalidPaymentStateException;
import com.taca.paymentwallet.domain.payment.PaymentMethod;
import com.taca.paymentwallet.domain.payment.PaymentStatus;
import com.taca.paymentwallet.domain.valueobject.PaymentId;
import com.taca.paymentwallet.domain.valueobject.OrderId;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class VoidCodPaymentService {
    private final PaymentRepositoryPort payments;
    private final OutboxPort outbox;
    private final ClockPort clock;
    private final TransactionPort tx;

    public VoidCodPaymentService(PaymentRepositoryPort payments, OutboxPort outbox, ClockPort clock,
                                 TransactionPort tx) {
        this.payments = Objects.requireNonNull(payments);
        this.outbox = Objects.requireNonNull(outbox);
        this.clock = Objects.requireNonNull(clock);
        this.tx = Objects.requireNonNull(tx);
    }

    public String voidGroup(UUID id) {
        return tx.execute(() -> {
            PaymentId paymentId = new PaymentId(id);
            var payment = payments.findByIdForUpdate(paymentId)
                    .orElseThrow(() -> new PaymentNotFoundException(paymentId));
            if (payment.method() != PaymentMethod.COD)
                throw new InvalidPaymentStateException(payment.status(), "void COD group");
            if (payment.status() == PaymentStatus.FAILED) return "FAILED";
            if (payment.status() != PaymentStatus.PENDING_COD || payment.capturedAmount().isPositive())
                throw new InvalidPaymentStateException(payment.status(), "void COD group");
            var now = clock.now();
            for (var order : payment.orders())
                if (order.isCodPending()) payment.failCodOrder(order.orderId(), now, "ORDER_CANCELLED");
            if (payment.status() != PaymentStatus.FAILED)
                throw new IllegalStateException("COD group did not reach FAILED");
            payments.save(payment);
            outbox.saveAll(payment.domainEvents());
            payment.clearDomainEvents();
            return payment.status().name();
        });
    }

    public String voidOrder(UUID id, UUID orderId) {
        return tx.execute(() -> {
            OrderId childId = new OrderId(orderId);
            PaymentId paymentId = new PaymentId(id);
            var payment = payments.findByIdForUpdate(paymentId)
                    .orElseThrow(() -> new PaymentNotFoundException(paymentId));
            if (payment.method() != PaymentMethod.COD)
                throw new InvalidPaymentStateException(payment.status(), "void COD order");
            var child = payment.orders().stream().filter(order -> order.orderId().equals(childId))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Order does not belong to payment"));
            if (child.isCodPending()) {
                payment.failCodOrder(childId, clock.now(), "ORDER_CANCELLED");
                payments.save(payment);
                outbox.saveAll(payment.domainEvents());
                payment.clearDomainEvents();
            } else if (!child.isCodFailed()) {
                throw new InvalidPaymentStateException(payment.status(), "void captured COD order");
            }
            return "FAILED";
        });
    }
}
