package com.taca.paymentwallet.application.exception;

public class ShopEligibilityUnavailableException extends ApplicationException {
    public ShopEligibilityUnavailableException() {
        super("Unable to verify shop eligibility");
    }

    public ShopEligibilityUnavailableException(Throwable cause) {
        super("Unable to verify shop eligibility", cause);
    }
}
