package com.taca.paymentwallet.application.security;

import com.taca.paymentwallet.application.exception.PaymentNotFoundException;
import com.taca.paymentwallet.application.result.GetPaymentResult;
import com.taca.paymentwallet.domain.valueobject.PaymentId;

import java.util.Objects;

public class PaymentVisibilityPolicy {

    private final AuthenticationGuard authenticationGuard;

    public PaymentVisibilityPolicy(
            AuthenticationGuard authenticationGuard
    ) {
        this.authenticationGuard =
                Objects.requireNonNull(authenticationGuard);
    }

    public void requireAuthenticatedCaller() {
        if (!isOrderCommerceInternal()) {
            authenticationGuard.requireActor();
        }
    }

    public void requireCanView(
            GetPaymentResult payment
    ) {
        Objects.requireNonNull(
                payment,
                "payment must not be null"
        );

        if (isOrderCommerceInternal()) {
            return;
        }

        ActorContext actor = authenticationGuard.requireActor();

        if (actor.hasRole(SecurityRoles.FINANCE_OPS)) {
            return;
        }

        if (actor.userId()
                .equals(payment.buyerUserId())) {
            return;
        }

        throw new PaymentNotFoundException(new PaymentId(payment.paymentId()));
    }

    private boolean isOrderCommerceInternal() {
        return InternalCallerContextHolder.current()
                .map(context ->
                        context.service()
                                == InternalService.ORDER_COMMERCE
                )
                .orElse(false);
    }
}
