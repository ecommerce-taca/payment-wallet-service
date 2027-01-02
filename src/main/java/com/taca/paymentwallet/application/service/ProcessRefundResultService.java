package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.command.ProcessRefundResultCommand;
import com.taca.paymentwallet.application.exception.PaymentNotFoundException;
import com.taca.paymentwallet.application.exception.RefundAmountMismatchException;
import com.taca.paymentwallet.application.exception.RefundNotFoundException;
import com.taca.paymentwallet.application.exception.WalletNotFoundException;
import com.taca.paymentwallet.application.port.in.ProcessRefundResultUseCase;
import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.application.refund.RefundResultProcessingAction;
import com.taca.paymentwallet.application.refund.RefundResultStatus;
import com.taca.paymentwallet.application.result.ProcessRefundResult;
import com.taca.paymentwallet.domain.finance.RefundAllocationCalculator;
import com.taca.paymentwallet.domain.payment.Payment;
import com.taca.paymentwallet.domain.payment.PaymentAllocation;
import com.taca.paymentwallet.domain.refund.Refund;
import com.taca.paymentwallet.domain.refund.RefundAllocation;
import com.taca.paymentwallet.domain.refund.RefundStatus;
import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.domain.valueobject.PaymentAllocationId;
import com.taca.paymentwallet.domain.valueobject.PaymentId;
import com.taca.paymentwallet.domain.valueobject.RefundId;
import com.taca.paymentwallet.domain.valueobject.WalletId;
import com.taca.paymentwallet.domain.wallet.LedgerPosting;
import com.taca.paymentwallet.domain.wallet.LedgerPostingFactory;
import com.taca.paymentwallet.domain.wallet.Wallet;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

public class ProcessRefundResultService implements ProcessRefundResultUseCase {

    private final RefundRepositoryPort refundRepository;
    private final PaymentRepositoryPort paymentRepository;
    private final PaymentAllocationRepositoryPort paymentAllocationRepository;
    private final RefundAllocationRepositoryPort refundAllocationRepository;
    private final LedgerPostingRepositoryPort ledgerPostingRepository;
    private final LedgerAccountLookupPort ledgerAccountLookupPort;
    private final WalletRepositoryPort walletRepository;
    private final OutboxPort outboxPort;
    private final TransactionPort transactionPort;
    private final com.taca.paymentwallet.application.port.out.IdGeneratorPort idGeneratorPort;
    private final RefundAllocationCalculator refundAllocationCalculator;
    private final LedgerPostingFactory ledgerPostingFactory;
    private final BusinessMetricsPort businessMetrics;

    public ProcessRefundResultService(
            RefundRepositoryPort refundRepository,
            PaymentRepositoryPort paymentRepository,
            PaymentAllocationRepositoryPort paymentAllocationRepository,
            RefundAllocationRepositoryPort refundAllocationRepository,
            LedgerPostingRepositoryPort ledgerPostingRepository,
            LedgerAccountLookupPort ledgerAccountLookupPort,
            WalletRepositoryPort walletRepository,
            OutboxPort outboxPort,
            TransactionPort transactionPort,
            com.taca.paymentwallet.application.port.out.IdGeneratorPort idGeneratorPort,
            RefundAllocationCalculator refundAllocationCalculator,
            LedgerPostingFactory ledgerPostingFactory,
            BusinessMetricsPort businessMetrics
    ) {
        this.refundRepository = Objects.requireNonNull(refundRepository);
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.paymentAllocationRepository = Objects.requireNonNull(paymentAllocationRepository);
        this.refundAllocationRepository = Objects.requireNonNull(refundAllocationRepository);
        this.ledgerPostingRepository = Objects.requireNonNull(ledgerPostingRepository);
        this.ledgerAccountLookupPort = Objects.requireNonNull(ledgerAccountLookupPort);
        this.walletRepository = Objects.requireNonNull(walletRepository);
        this.outboxPort = Objects.requireNonNull(outboxPort);
        this.transactionPort = Objects.requireNonNull(transactionPort);
        this.idGeneratorPort = Objects.requireNonNull(idGeneratorPort);
        this.refundAllocationCalculator = Objects.requireNonNull(refundAllocationCalculator);
        this.ledgerPostingFactory = Objects.requireNonNull(ledgerPostingFactory);
        this.businessMetrics = Objects.requireNonNull(businessMetrics);
    }

    @Override
    public ProcessRefundResult execute(ProcessRefundResultCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        ProcessRefundResult result = transactionPort.execute(() -> process(command));

        businessMetrics.recordRefund(
                result.refundStatus(),
                result.action().name()
        );

        return result;
    }

    private ProcessRefundResult process(ProcessRefundResultCommand command) {
        RefundId refundId = new RefundId(command.refundId());

        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new RefundNotFoundException(refundId));

        Payment payment = paymentRepository.findByIdForUpdate(refund.paymentId())
                .orElseThrow(() -> new PaymentNotFoundException(refund.paymentId()));

        if (isTerminal(refund)) {
            return toResult(refund, payment, RefundResultProcessingAction.DUPLICATE);
        }

        ensureAmountMatches(refund, new Money(command.amount(), command.currency()));

        if (command.status() == RefundResultStatus.FAILED) {
            refund.markFailed(command.failureCode());
            refundRepository.save(refund);
            outboxPort.saveAll(refund.domainEvents());
            refund.clearDomainEvents();

            return toResult(refund, payment, RefundResultProcessingAction.APPLIED);
        }

        applySuccessfulRefund(refund, payment);

        return toResult(refund, payment, RefundResultProcessingAction.APPLIED);
    }

    private void applySuccessfulRefund(Refund refund, Payment payment) {
        List<PaymentAllocation> paymentAllocations =
                paymentAllocationRepository.findByPaymentId(payment.id());

        List<PaymentAllocationId> existingAllocationIds = paymentAllocations.stream()
                .map(PaymentAllocation::id)
                .toList();

        Map<PaymentAllocationId, RefundAllocation> alreadyRefunded =
                refundAllocationRepository.findRefundedTotalsByPaymentAllocationIds(existingAllocationIds);

        List<RefundAllocation> refundAllocations = refundAllocationCalculator.allocate(
                refund.amount(),
                paymentAllocations,
                alreadyRefunded,
                refund.orderId()
        );

        List<PaymentAllocationId> allocationIds = refundAllocations.stream()
                .map(RefundAllocation::paymentAllocationId)
                .toList();

        Map<PaymentAllocationId, PaymentAllocation> allocationById = paymentAllocations.stream()
                .collect(Collectors.toMap(PaymentAllocation::id, a -> a, (a, b) -> a, LinkedHashMap::new));

        Set<PaymentAllocationId> settledIds = ledgerAccountLookupPort.settledAllocationIds(allocationIds);

        // Lock and debit seller wallets in deterministic WalletId order to prevent AB-BA deadlocks
        Map<WalletId, WalletDebit> debitsByWallet = new TreeMap<>(Comparator.comparing(WalletId::value));
        for (RefundAllocation refundAllocation : refundAllocations) {
            if (!refundAllocation.sellerReversal().isPositive()) {
                continue;
            }
            PaymentAllocation source = allocationById.get(refundAllocation.paymentAllocationId());
            if (source == null) {
                throw new IllegalStateException(
                        "PaymentAllocation missing for refund allocation: "
                                + refundAllocation.paymentAllocationId().value()
                );
            }
            boolean settled = settledIds.contains(source.id());
            debitsByWallet.compute(source.walletId(), (ignored, current) -> {
                Money pending = current == null ? Money.vnd(0) : current.pending();
                Money available = current == null ? Money.vnd(0) : current.available();
                return settled
                        ? new WalletDebit(pending, available.add(refundAllocation.sellerReversal()))
                        : new WalletDebit(pending.add(refundAllocation.sellerReversal()), available);
            });
        }

        LedgerPosting posting = ledgerPostingFactory.createRefundSuccessPosting(
                idGeneratorPort.nextLedgerPostingId(),
                refund.id(),
                ledgerAccountLookupPort.refundClearingAccount(),
                ledgerAccountLookupPort.platformCommissionAccount(),
                ledgerAccountLookupPort.taxPayableAccount(),
                ledgerAccountLookupPort.sellerRefundAccountsFor(allocationIds),
                refundAllocations
        );

        for (Map.Entry<WalletId, WalletDebit> entry : debitsByWallet.entrySet()) {
            Wallet wallet = walletRepository.findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new WalletNotFoundException(entry.getKey()));
            if (entry.getValue().pending().isPositive()) {
                wallet.debitPending(entry.getValue().pending());
            }
            if (entry.getValue().available().isPositive()) {
                wallet.debitAvailable(entry.getValue().available());
            }
            walletRepository.save(wallet);
        }

        refund.markSucceeded();
        payment.markRefundSucceeded(refund.amount());

        paymentRepository.save(payment);
        refundRepository.save(refund);
        refundAllocationRepository.saveAll(
                refund.id(),
                refundAllocations
        );
        ledgerPostingRepository.save(posting);

        outboxPort.saveAll(refund.domainEvents());
        outboxPort.saveAll(payment.domainEvents());

        refund.clearDomainEvents();
        payment.clearDomainEvents();
    }

    private record WalletDebit(Money pending, Money available) {
    }

    private boolean isTerminal(Refund refund) {
        return refund.status() == RefundStatus.SUCCESS
                || refund.status() == RefundStatus.FAILED
                || refund.status() == RefundStatus.CANCELLED;
    }

    private void ensureAmountMatches(Refund refund, Money actual) {
        if (!refund.amount().equals(actual)) {
            throw new RefundAmountMismatchException(
                    refund.id(),
                    refund.amount(),
                    actual
            );
        }
    }

    private ProcessRefundResult toResult(
            Refund refund,
            Payment payment,
            RefundResultProcessingAction action
    ) {
        return new ProcessRefundResult(
                refund.id().value(),
                payment.id().value(),
                refund.status().name(),
                payment.status().name(),
                action
        );
    }
}