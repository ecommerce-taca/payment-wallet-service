package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.port.out.ClockPort;
import com.taca.paymentwallet.application.port.out.PaymentAttemptRepositoryPort;
import com.taca.paymentwallet.application.port.out.PaymentRepositoryPort;
import com.taca.paymentwallet.application.port.out.OutboxPort;
import com.taca.paymentwallet.application.port.out.TransactionPort;
import com.taca.paymentwallet.domain.payment.PaymentAttemptStatus;
import com.taca.paymentwallet.domain.payment.PaymentStatus;
import com.taca.paymentwallet.domain.valueobject.PaymentId;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.payment.expiry.enabled", havingValue = "true")
public class ExpireVnpayPaymentsService {
    private final PaymentAttemptRepositoryPort attempts;
    private final PaymentRepositoryPort payments;
    private final OutboxPort outbox;
    private final ClockPort clock;
    private final TransactionPort transaction;

    public ExpireVnpayPaymentsService(PaymentAttemptRepositoryPort attempts, PaymentRepositoryPort payments,
                                      OutboxPort outbox, ClockPort clock, TransactionPort transaction) {
        this.attempts = Objects.requireNonNull(attempts);
        this.payments = Objects.requireNonNull(payments);
        this.outbox = Objects.requireNonNull(outbox);
        this.clock = Objects.requireNonNull(clock);
        this.transaction = Objects.requireNonNull(transaction);
    }

    @Scheduled(fixedDelayString = "${app.payment.expiry.poll-interval-ms:30000}")
    public void expire() {
        for (var attempt : attempts.findExpiredPending("VNPAY", clock.now())) {
            try {
                transaction.execute(() -> {
                    var payment = payments.findByIdForUpdate(attempt.paymentId()).orElse(null);
                    if (payment == null || payment.status() != PaymentStatus.PENDING) return;
                    var current = attempts.findByProviderAndProviderTransactionRef(
                            attempt.provider(), attempt.providerTransactionRef()).orElse(null);
                    if (current == null || current.status() != PaymentAttemptStatus.PENDING
                            || current.expiresAt().isAfter(clock.now())) return;
                    current.markExpired(clock.now());
                    payment.markExpired();
                    attempts.save(current);
                    payments.save(payment);
                    outbox.saveAll(payment.domainEvents());
                    payment.clearDomainEvents();
                });
            } catch (RuntimeException ignored) {
                // The next scheduled pass retries the whole DB transaction.
            }
        }
    }
}
