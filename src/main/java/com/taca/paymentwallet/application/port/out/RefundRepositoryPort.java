package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.refund.Refund;
import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.domain.valueobject.OrderId;
import com.taca.paymentwallet.domain.valueobject.PaymentId;
import com.taca.paymentwallet.domain.valueobject.RefundId;

import java.util.Optional;

public interface RefundRepositoryPort {

    Optional<Refund> findById(RefundId refundId);

    Money sumPendingRefundAmount(PaymentId paymentId);

    default Money sumPendingRefundAmountForOrder(PaymentId paymentId, OrderId orderId) {
        return Money.vnd(0);
    }

    default Money sumSucceededRefundAmountForOrder(PaymentId paymentId, OrderId orderId) {
        return Money.vnd(0);
    }

    Refund save(Refund refund);

    default Optional<Refund> findByIdForUpdate(RefundId refundId) {
        return findById(refundId);
    }
}
