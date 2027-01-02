package com.taca.paymentwallet.domain.finance;

import com.taca.paymentwallet.domain.payment.PaymentAllocation;
import com.taca.paymentwallet.domain.refund.RefundAllocation;
import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.domain.valueobject.OrderId;
import com.taca.paymentwallet.domain.valueobject.PaymentAllocationId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class RefundAllocationCalculator {

    public List<RefundAllocation> allocate(
            Money refundAmount,
            List<PaymentAllocation> paymentAllocations
    ) {
        return allocate(refundAmount, paymentAllocations, Map.of(), null);
    }

    public List<RefundAllocation> allocate(
            Money refundAmount,
            List<PaymentAllocation> paymentAllocations,
            Map<PaymentAllocationId, RefundAllocation> alreadyRefundedByAllocationId,
            OrderId targetOrderId
    ) {
        if (refundAmount == null || !refundAmount.isPositive()) {
            throw new IllegalArgumentException("refundAmount must be positive");
        }

        if (paymentAllocations == null || paymentAllocations.isEmpty()) {
            throw new IllegalArgumentException("paymentAllocations must not be empty");
        }

        Map<PaymentAllocationId, RefundAllocation> priorMap =
                alreadyRefundedByAllocationId == null ? Map.of() : alreadyRefundedByAllocationId;

        List<PaymentAllocation> candidates = targetOrderId == null
                ? paymentAllocations
                : paymentAllocations.stream()
                        .filter(pa -> targetOrderId.equals(pa.orderId()))
                        .toList();

        if (candidates.isEmpty()) {
            throw new IllegalArgumentException(
                    "No payment allocation found for orderId: " + targetOrderId.value()
            );
        }

        List<RemainingAllocation> available = new ArrayList<>();
        Money totalRemainingGross = Money.vnd(0);

        for (PaymentAllocation allocation : candidates) {
            RefundAllocation prior = priorMap.get(allocation.id());
            long priorGross = prior == null ? 0L : prior.grossAmount().amount();
            long priorCommission = prior == null ? 0L : prior.commissionReversal().amount();
            long priorTax = prior == null ? 0L : prior.taxReversal().amount();
            long priorSeller = prior == null ? 0L : prior.sellerReversal().amount();

            long remGross = allocation.grossAmount().amount() - priorGross;
            long remCommission = allocation.commissionAmount().amount() - priorCommission;
            long remTax = allocation.taxAmount().amount() - priorTax;
            long remSeller = allocation.sellerNetAmount().amount() - priorSeller;

            if (remGross < 0 || remCommission < 0 || remTax < 0 || remSeller < 0) {
                throw new IllegalStateException(
                        "Prior refund allocations exceed original payment allocation: "
                                + allocation.id().value()
                );
            }

            if (remGross == 0) {
                continue;
            }

            available.add(new RemainingAllocation(
                    allocation.id(),
                    allocation.grossAmount().amount(),
                    allocation.commissionAmount().amount(),
                    allocation.taxAmount().amount(),
                    remGross,
                    remCommission,
                    remTax,
                    remSeller
            ));
            totalRemainingGross = totalRemainingGross.add(Money.vnd(remGross));
        }

        // Preserve merchandise-only cap (F-01 shipping refund policy is intentionally NOT assumed here).
        if (refundAmount.isGreaterThan(totalRemainingGross)) {
            throw new IllegalArgumentException("refundAmount must not exceed total allocation gross amount");
        }

        List<RefundAllocation> result = new ArrayList<>();
        long remaining = refundAmount.amount();

        for (RemainingAllocation alloc : available) {
            if (remaining == 0) {
                break;
            }

            long currentGrossAmount = Math.min(remaining, alloc.remGross());
            Money currentGross = Money.vnd(currentGrossAmount);

            Money commissionReversal;
            Money taxReversal;
            Money sellerReversal;

            if (currentGrossAmount == alloc.remGross()) {
                // Exact cumulative reconciliation when exhausting the remaining allocation balance.
                commissionReversal = Money.vnd(alloc.remCommission());
                taxReversal = Money.vnd(alloc.remTax());
                sellerReversal = Money.vnd(alloc.remSeller());
            } else {
                long comm = Math.min(
                        alloc.remCommission(),
                        reverseComponent(currentGrossAmount, alloc.origCommission(), alloc.origGross())
                );
                long tax = Math.min(
                        alloc.remTax(),
                        reverseComponent(currentGrossAmount, alloc.origTax(), alloc.origGross())
                );
                long seller = currentGrossAmount - comm - tax;
                if (seller > alloc.remSeller()) {
                    long excess = seller - alloc.remSeller();
                    seller = alloc.remSeller();
                    long addToComm = Math.min(excess, alloc.remCommission() - comm);
                    comm += addToComm;
                    tax += excess - addToComm;
                } else if (seller < 0) {
                    long deficit = -seller;
                    seller = 0;
                    long subFromComm = Math.min(deficit, comm);
                    comm -= subFromComm;
                    tax -= deficit - subFromComm;
                }
                commissionReversal = Money.vnd(comm);
                taxReversal = Money.vnd(tax);
                sellerReversal = Money.vnd(seller);
            }

            result.add(new RefundAllocation(
                    alloc.id(),
                    currentGross,
                    commissionReversal,
                    taxReversal,
                    sellerReversal
            ));

            remaining -= currentGrossAmount;
        }

        return List.copyOf(result);
    }

    private long reverseComponent(long refundPart, long originalComponent, long originalGross) {
        if (originalComponent == 0 || refundPart == 0) {
            return 0L;
        }
        return BigDecimal.valueOf(refundPart)
                .multiply(BigDecimal.valueOf(originalComponent))
                .divide(BigDecimal.valueOf(originalGross), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    private record RemainingAllocation(
            PaymentAllocationId id,
            long origGross,
            long origCommission,
            long origTax,
            long remGross,
            long remCommission,
            long remTax,
            long remSeller
    ) {
    }
}
