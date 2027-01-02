package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.refund.RefundAllocation;
import com.taca.paymentwallet.domain.valueobject.PaymentAllocationId;
import com.taca.paymentwallet.domain.valueobject.RefundId;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface RefundAllocationRepositoryPort {

    void saveAll(
            RefundId refundId,
            List<RefundAllocation> refundAllocations
    );

    default Map<PaymentAllocationId, RefundAllocation> findRefundedTotalsByPaymentAllocationIds(
            Collection<PaymentAllocationId> paymentAllocationIds
    ) {
        return Map.of();
    }
}
