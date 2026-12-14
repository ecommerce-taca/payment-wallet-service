package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.payment.PaymentAttempt;
import com.taca.paymentwallet.domain.valueobject.PaymentId;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

public interface PaymentAttemptRepositoryPort {

    PaymentAttempt save(PaymentAttempt attempt);

    Optional<PaymentAttempt>
    findByProviderAndProviderTransactionRef(
            String provider,
            String providerTransactionRef
    );

    List<PaymentAttempt> findByPaymentId(
            PaymentId paymentId
    );

    boolean existsPendingByPaymentId(
            PaymentId paymentId
    );

    default List<PaymentAttempt> findExpiredPending(String provider, Instant now) {
        return List.of();
    }

    default List<PaymentAttempt> findByStatus(PaymentId paymentId, com.taca.paymentwallet.domain.payment.PaymentAttemptStatus status) {
        return findByPaymentId(paymentId).stream().filter(attempt -> attempt.status() == status).toList();
    }
}
