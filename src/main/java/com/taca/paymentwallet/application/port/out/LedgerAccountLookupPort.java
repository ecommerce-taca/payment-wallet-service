package com.taca.paymentwallet.application.port.out;

import com.taca.paymentwallet.domain.valueobject.LedgerAccountId;
import com.taca.paymentwallet.domain.valueobject.PaymentAllocationId;
import com.taca.paymentwallet.domain.valueobject.ShopId;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface LedgerAccountLookupPort {

    LedgerAccountId vnpayClearingAccount();

    LedgerAccountId platformCommissionAccount();

    LedgerAccountId taxPayableAccount();

    LedgerAccountId shipmentPayableAccount();

    Map<ShopId, LedgerAccountId> sellerPendingAccountsFor(List<ShopId> shopIds);

    LedgerAccountId refundClearingAccount();

    Map<PaymentAllocationId, LedgerAccountId> sellerRefundAccountsFor(
            List<PaymentAllocationId> paymentAllocationIds
    );

    default Set<PaymentAllocationId> settledAllocationIds(
            List<PaymentAllocationId> paymentAllocationIds
    ) {
        return Set.of();
    }

    LedgerAccountId sellerAvailableAccount(ShopId shopId);

    LedgerAccountId payoutClearingAccount();

    LedgerAccountId codClearingAccount();
}
