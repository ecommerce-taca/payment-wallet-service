package com.taca.paymentwallet.application.exception;

public class SellerWalletRecoveryRequiredException extends ApplicationException {
    public SellerWalletRecoveryRequiredException() {
        super("Seller wallet requires financial reconciliation");
    }
}
