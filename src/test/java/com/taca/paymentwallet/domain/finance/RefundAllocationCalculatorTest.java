package com.taca.paymentwallet.domain.finance;

import com.taca.paymentwallet.domain.payment.PaymentAllocation;
import com.taca.paymentwallet.domain.refund.RefundAllocation;
import com.taca.paymentwallet.domain.valueobject.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RefundAllocationCalculatorTest {
    private final RefundAllocationCalculator calculator = new RefundAllocationCalculator();

    @Test
    void allocatesStrictlyToTargetOrderAndNeverFallsBackToFirstAllocation() {
        PaymentId paymentId = new PaymentId(UUID.randomUUID());
        OrderId orderA = new OrderId(UUID.randomUUID());
        OrderId orderB = new OrderId(UUID.randomUUID());
        OrderId unknownOrder = new OrderId(UUID.randomUUID());

        PaymentAllocation allocA = allocation(paymentId, orderA, 100_000, 10_000, 5_000, 85_000);
        PaymentAllocation allocB = allocation(paymentId, orderB, 200_000, 20_000, 10_000, 170_000);

        List<RefundAllocation> refundB = calculator.allocate(
                Money.vnd(150_000),
                List.of(allocA, allocB),
                Map.of(),
                orderB
        );
        assertEquals(1, refundB.size());
        assertEquals(allocB.id(), refundB.getFirst().paymentAllocationId());
        assertEquals(Money.vnd(150_000), refundB.getFirst().grossAmount());

        assertThrows(IllegalArgumentException.class, () -> calculator.allocate(
                Money.vnd(10_000),
                List.of(allocA, allocB),
                Map.of(),
                unknownOrder
        ));
    }

    @Test
    void sequentialRefundsRespectPriorAllocationsAndPreventOverRefunding() {
        PaymentId paymentId = new PaymentId(UUID.randomUUID());
        OrderId orderA = new OrderId(UUID.randomUUID());
        OrderId orderB = new OrderId(UUID.randomUUID());

        PaymentAllocation allocA = allocation(paymentId, orderA, 100_000, 10_000, 5_000, 85_000);
        PaymentAllocation allocB = allocation(paymentId, orderB, 200_000, 20_000, 10_000, 170_000);

        // Refund order A completely first
        List<RefundAllocation> first = calculator.allocate(Money.vnd(100_000), List.of(allocA, allocB));
        assertEquals(1, first.size());
        assertEquals(allocA.id(), first.getFirst().paymentAllocationId());

        // Refund 120,000 next without orderId -> must skip exhausted allocA and allocate to allocB!
        Map<PaymentAllocationId, RefundAllocation> prior = Map.of(allocA.id(), first.getFirst());
        List<RefundAllocation> second = calculator.allocate(Money.vnd(120_000), List.of(allocA, allocB), prior, null);
        assertEquals(1, second.size());
        assertEquals(allocB.id(), second.getFirst().paymentAllocationId());
        assertEquals(Money.vnd(120_000), second.getFirst().grossAmount());

        // Attempting to refund 100,000 more when only 80,000 remains must fail!
        Map<PaymentAllocationId, RefundAllocation> priorAfterSecond = Map.of(
                allocA.id(), first.getFirst(),
                allocB.id(), second.getFirst()
        );
        assertThrows(IllegalArgumentException.class, () ->
                calculator.allocate(Money.vnd(100_000), List.of(allocA, allocB), priorAfterSecond, null));
    }

    @Test
    void sequentialPartialRefundsReconcileExactCumulativeRoundingDrift() {
        PaymentId paymentId = new PaymentId(UUID.randomUUID());
        OrderId orderA = new OrderId(UUID.randomUUID());
        // Odd gross/commission/tax ratio to force rounding
        PaymentAllocation alloc = allocation(paymentId, orderA, 100, 10, 7, 83);

        List<RefundAllocation> r1 = calculator.allocate(Money.vnd(33), List.of(alloc), Map.of(), orderA);
        RefundAllocation a1 = r1.getFirst();

        List<RefundAllocation> r2 = calculator.allocate(Money.vnd(33), List.of(alloc), Map.of(alloc.id(), a1), orderA);
        RefundAllocation a2 = r2.getFirst();

        RefundAllocation sum12 = new RefundAllocation(
                alloc.id(),
                a1.grossAmount().add(a2.grossAmount()),
                a1.commissionReversal().add(a2.commissionReversal()),
                a1.taxReversal().add(a2.taxReversal()),
                a1.sellerReversal().add(a2.sellerReversal())
        );

        List<RefundAllocation> r3 = calculator.allocate(Money.vnd(34), List.of(alloc), Map.of(alloc.id(), sum12), orderA);
        RefundAllocation a3 = r3.getFirst();

        assertEquals(Money.vnd(100), sum12.grossAmount().add(a3.grossAmount()));
        assertEquals(Money.vnd(10), sum12.commissionReversal().add(a3.commissionReversal()));
        assertEquals(Money.vnd(7), sum12.taxReversal().add(a3.taxReversal()));
        assertEquals(Money.vnd(83), sum12.sellerReversal().add(a3.sellerReversal()));
    }

    @Test
    void blocksRefundExceedingMerchandiseGrossWithoutAssumingShippingPolicy() {
        PaymentId paymentId = new PaymentId(UUID.randomUUID());
        OrderId orderA = new OrderId(UUID.randomUUID());
        // Merchandise allocation is 90,000 (excluding 10,000 shipping fee paid by buyer)
        PaymentAllocation alloc = allocation(paymentId, orderA, 90_000, 9_000, 4_500, 76_500);

        assertThrows(IllegalArgumentException.class, () ->
                calculator.allocate(Money.vnd(100_000), List.of(alloc), Map.of(), orderA));
    }

    private PaymentAllocation allocation(PaymentId paymentId, OrderId orderId,
            long gross, long commission, long tax, long sellerNet) {
        return new PaymentAllocation(
                new PaymentAllocationId(UUID.randomUUID()),
                paymentId,
                orderId,
                new ShopId(UUID.randomUUID()),
                new WalletId(UUID.randomUUID()),
                Money.vnd(gross),
                Money.vnd(commission),
                Money.vnd(tax),
                Money.vnd(sellerNet),
                new FeeConfigId(UUID.randomUUID()),
                new TaxConfigId(UUID.randomUUID())
        );
    }
}
