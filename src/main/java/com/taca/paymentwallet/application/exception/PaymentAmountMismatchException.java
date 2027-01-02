package com.taca.paymentwallet.application.exception;

import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.domain.valueobject.PaymentId;

public class PaymentAmountMismatchException extends ApplicationException {

    private final PaymentId paymentId;
    private final Money expected;
    private final Money actual;

    public PaymentAmountMismatchException(
            PaymentId paymentId,
            Money expected,
            Money actual
    ) {
        super("Payment amount mismatch for payment "
                + paymentId.value()
                + ", expected="
                + expected.amount()
                + " "
                + expected.currency()
                + ", actual="
                + actual.amount()
                + " "
                + actual.currency());
        this.paymentId = paymentId;
        this.expected = expected;
        this.actual = actual;
    }

    public PaymentId paymentId() {
        return paymentId;
    }

    public Money expected() {
        return expected;
    }

    public Money actual() {
        return actual;
    }
}
