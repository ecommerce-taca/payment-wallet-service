package com.taca.paymentwallet.infrastructure.persistence.projection;

public interface AdminPaymentReconciliationProjection {

    String getPaymentId();

    String getProvider();

    String getLocalStatus();

    String getProviderStatus();

    Long getAmount();

    Boolean getLedgerCaptured();
}
