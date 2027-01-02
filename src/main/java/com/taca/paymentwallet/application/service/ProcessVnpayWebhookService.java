package com.taca.paymentwallet.application.service;

import com.taca.paymentwallet.application.command.ProcessVnpayWebhookCommand;
import com.taca.paymentwallet.application.exception.PaymentAmountMismatchException;
import com.taca.paymentwallet.application.exception.PaymentAttemptNotFoundException;
import com.taca.paymentwallet.application.exception.PaymentNotFoundException;
import com.taca.paymentwallet.application.exception.WalletNotFoundException;
import com.taca.paymentwallet.application.fee.PaymentFeePolicy;
import com.taca.paymentwallet.application.paymentevent.PaymentProviderEvent;
import com.taca.paymentwallet.application.paymentevent.PaymentProviderEventStatus;
import com.taca.paymentwallet.application.port.in.ProcessVnpayWebhookUseCase;
import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.application.result.ProcessVnpayWebhookResult;
import com.taca.paymentwallet.application.result.WebhookProcessingAction;
import com.taca.paymentwallet.domain.finance.AllocationCalculator;
import com.taca.paymentwallet.domain.payment.*;
import com.taca.paymentwallet.domain.valueobject.*;
import com.taca.paymentwallet.domain.wallet.LedgerPosting;
import com.taca.paymentwallet.domain.wallet.LedgerPostingFactory;
import com.taca.paymentwallet.domain.wallet.Wallet;
import com.taca.paymentwallet.domain.wallet.WalletAllocatedEvent;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ProcessVnpayWebhookService implements ProcessVnpayWebhookUseCase {

    private static final Logger log = LoggerFactory.getLogger(ProcessVnpayWebhookService.class);
    private static final String PROVIDER = "VNPAY";
    private static final String VNPAY_SUCCESS_CODE = "00";

    private final PaymentRepositoryPort paymentRepository;
    private final PaymentProviderEventPort paymentProviderEventPort;
    private final PaymentAllocationRepositoryPort paymentAllocationRepository;
    private final WalletRepositoryPort walletRepository;
    private final LedgerPostingRepositoryPort ledgerPostingRepository;
    private final LedgerAccountLookupPort ledgerAccountLookupPort;
    private final FeePolicyPort feePolicyPort;
    private final VnpayWebhookVerifierPort vnpayWebhookVerifierPort;
    private final IdGeneratorPort idGeneratorPort;
    private final ClockPort clockPort;
    private final OutboxPort outboxPort;
    private final TransactionPort transactionPort;
    private final AllocationCalculator allocationCalculator;
    private final LedgerPostingFactory ledgerPostingFactory;
    private final PaymentAttemptRepositoryPort paymentAttemptRepository;
    private final BusinessMetricsPort businessMetrics;

    public ProcessVnpayWebhookService(
            PaymentRepositoryPort paymentRepository,
            PaymentAttemptRepositoryPort paymentAttemptRepository,
            PaymentProviderEventPort paymentProviderEventPort,
            PaymentAllocationRepositoryPort paymentAllocationRepository,
            WalletRepositoryPort walletRepository,
            LedgerPostingRepositoryPort ledgerPostingRepository,
            LedgerAccountLookupPort ledgerAccountLookupPort,
            FeePolicyPort feePolicyPort,
            VnpayWebhookVerifierPort vnpayWebhookVerifierPort,
            IdGeneratorPort idGeneratorPort,
            ClockPort clockPort,
            OutboxPort outboxPort,
            TransactionPort transactionPort,
            AllocationCalculator allocationCalculator,
            LedgerPostingFactory ledgerPostingFactory,
            BusinessMetricsPort businessMetrics
    ) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository);
        this.paymentAttemptRepository = Objects.requireNonNull(paymentAttemptRepository);
        this.paymentProviderEventPort = Objects.requireNonNull(paymentProviderEventPort);
        this.paymentAllocationRepository = Objects.requireNonNull(paymentAllocationRepository);
        this.walletRepository = Objects.requireNonNull(walletRepository);
        this.ledgerPostingRepository = Objects.requireNonNull(ledgerPostingRepository);
        this.ledgerAccountLookupPort = Objects.requireNonNull(ledgerAccountLookupPort);
        this.feePolicyPort = Objects.requireNonNull(feePolicyPort);
        this.vnpayWebhookVerifierPort = Objects.requireNonNull(vnpayWebhookVerifierPort);
        this.idGeneratorPort = Objects.requireNonNull(idGeneratorPort);
        this.clockPort = Objects.requireNonNull(clockPort);
        this.outboxPort = Objects.requireNonNull(outboxPort);
        this.transactionPort = Objects.requireNonNull(transactionPort);
        this.allocationCalculator = Objects.requireNonNull(allocationCalculator);
        this.ledgerPostingFactory = Objects.requireNonNull(ledgerPostingFactory);
        this.businessMetrics = Objects.requireNonNull(businessMetrics);
    }

    @Override
    public ProcessVnpayWebhookResult execute(
            ProcessVnpayWebhookCommand command
    ) {
        Objects.requireNonNull(command, "command must not be null");

        vnpayWebhookVerifierPort.verify(command);

        ProcessVnpayWebhookResult result;
        try {
            result = transactionPort.execute(() -> process(command));
        } catch (PaymentAmountMismatchException ex) {
            recordMismatchAuditSafely(command, ex);
            throw ex;
        }

        businessMetrics.recordPayment(
                "VNPAY",
                result.paymentStatus(),
                result.action().name()
        );

        return result;
    }

    private ProcessVnpayWebhookResult process(
            ProcessVnpayWebhookCommand command
    ) {
        PaymentAttempt attempt =
                paymentAttemptRepository
                        .findByProviderAndProviderTransactionRef(
                                PROVIDER,
                                command.providerTransactionRef()
                        )
                        .orElseThrow(
                                () ->
                                        new PaymentAttemptNotFoundException(
                                                PROVIDER,
                                                command.providerTransactionRef()
                                        )
                        );

        PaymentId paymentId =
                attempt.paymentId();

        Money webhookAmount =
                new Money(
                        command.amount(),
                        command.currency()
                );

        boolean inserted =
                paymentProviderEventPort
                        .recordIfAbsent(
                                new PaymentProviderEvent(
                                        PROVIDER,
                                        command.providerEventId(),
                                        command.providerTransactionRef(),
                                        paymentId,
                                        command.responseCode(),
                                        command.transactionStatus(),
                                        webhookAmount,
                                        command.payloadHash(),
                                        clockPort.now(),
                                        PaymentProviderEventStatus.RECEIVED
                                )
                        );

        if (!inserted) {
            Payment payment =
                    paymentRepository
                            .findById(paymentId)
                            .orElseThrow(
                                    () -> new PaymentNotFoundException(paymentId)
                            );

            return new ProcessVnpayWebhookResult(
                    payment.id().value(),
                    payment.status().name(),
                    WebhookProcessingAction.DUPLICATE
            );
        }

        Payment payment =
                paymentRepository
                        .findByIdForUpdate(
                                paymentId
                        )
                        .orElseThrow(
                                () ->
                                        new PaymentNotFoundException(
                                                paymentId
                                        )
                        );

        if (isTerminal(payment)) {
            if (isVnpaySuccess(command) && payment.status() != PaymentStatus.FAILED) {
                log.error(
                        "Possible double charge detected: paymentId={}, providerEventId={}, txnRef={}, amount={}, currency={}",
                        payment.id().value(),
                        command.providerEventId(),
                        command.providerTransactionRef(),
                        webhookAmount.amount(),
                        webhookAmount.currency()
                );
                paymentProviderEventPort.markIgnored(
                        PROVIDER,
                        command.providerEventId(),
                        "POSSIBLE_DOUBLE_CHARGE"
                );
            } else {
                paymentProviderEventPort.markApplied(
                        PROVIDER,
                        command.providerEventId()
                );
            }

            return new ProcessVnpayWebhookResult(
                    payment.id().value(),
                    payment.status().name(),
                    WebhookProcessingAction.DUPLICATE
            );
        }

        ensureAmountMatches(
                payment,
                webhookAmount
        );

        if (payment.status() == PaymentStatus.EXPIRED && !isVnpaySuccess(command)) {
            paymentProviderEventPort.markApplied(PROVIDER, command.providerEventId());
            return new ProcessVnpayWebhookResult(payment.id().value(), payment.status().name(),
                    WebhookProcessingAction.DUPLICATE);
        }

        if (isVnpaySuccess(command)) {
            applySuccessfulPayment(
                    payment
            );

            markAttemptSucceeded(attempt);

        } else {
            applyFailedPayment(
                    payment,
                    attempt,
                    command
            );
        }

        paymentProviderEventPort.markApplied(
                PROVIDER,
                command.providerEventId()
        );

        return new ProcessVnpayWebhookResult(
                payment.id().value(),
                payment.status().name(),
                WebhookProcessingAction.APPLIED
        );
    }

    private void markAttemptSucceeded(PaymentAttempt attempt) {
        attempt.markSucceeded(clockPort.now());

        paymentAttemptRepository.save(attempt);
    }

    private void applyFailedPayment(
            Payment payment,
            PaymentAttempt attempt,
            ProcessVnpayWebhookCommand command
    ) {
        String failureCode =
                vnpayFailureCode(
                        command
                );

        payment.markFailed(failureCode);
        attempt.markFailed(failureCode, clockPort.now());

        paymentRepository.save(payment);
        paymentAttemptRepository.save(attempt);

        outboxPort.saveAll(payment.domainEvents());

        payment.clearDomainEvents();
    }

    private boolean isTerminal(Payment payment) {
        return payment.status() == PaymentStatus.SUCCESS
                || payment.status() == PaymentStatus.FAILED
                || payment.status() == PaymentStatus.PARTIALLY_REFUNDED
                || payment.status() == PaymentStatus.REFUNDED;
    }

    private void applySuccessfulPayment(Payment payment) {
        Map<ShopId, Wallet> walletsByShop =
                loadWalletsForUpdate(payment.orders());

        PaymentFeePolicy feePolicy =
                feePolicyPort.currentPaymentFeePolicy();

        Instant occurredAt = clockPort.now();

        payment.markSucceeded(occurredAt);

        List<PaymentAllocation> allocations =
                allocationCalculator.allocate(
                        payment.id(),
                        payment.orders(),
                        allocationIdsByOrder(payment.orders()),
                        walletIdsByShop(walletsByShop),
                        feePolicy.feeConfigId(),
                        feePolicy.taxConfigId(),
                        feePolicy.commissionRate(),
                        feePolicy.taxRate()
                );

        LedgerPosting posting =
                ledgerPostingFactory.createPaymentCapturePosting(
                        idGeneratorPort.nextLedgerPostingId(),
                        payment.id(),
                        ledgerAccountLookupPort.vnpayClearingAccount(),
                        ledgerAccountLookupPort.platformCommissionAccount(),
                        ledgerAccountLookupPort.taxPayableAccount(),
                        ledgerAccountLookupPort.shipmentPayableAccount(),
                        ledgerAccountLookupPort.sellerPendingAccountsFor(
                                distinctShopIds(payment.orders())
                        ),
                        allocations,
                        totalShippingFee(payment.orders())
                );

        creditSellerPendingWallets(
                allocations,
                walletsByShop
        );

        paymentRepository.save(payment);
        paymentAllocationRepository.saveAll(allocations);
        ledgerPostingRepository.save(posting);

        outboxPort.saveAll(payment.domainEvents());

        saveWalletAllocatedEvents(
                allocations,
                occurredAt
        );

        payment.clearDomainEvents();
    }

    private void saveWalletAllocatedEvents(
            List<PaymentAllocation> allocations,
            Instant occurredAt
    ) {
        for (PaymentAllocation allocation : allocations) {
            outboxPort.save(
                    WalletAllocatedEvent.from(
                            allocation,
                            occurredAt
                    )
            );
        }
    }

    private Map<ShopId, Wallet> loadWalletsForUpdate(
            List<PaymentOrder> orders
    ) {
        Map<ShopId, String> currencyByShop = new LinkedHashMap<>();
        orders.stream()
                .sorted(Comparator.comparing(order -> order.shopId().value().toString()))
                .forEach(order -> currencyByShop.putIfAbsent(order.shopId(), order.amount().currency()));

        Map<ShopId, Wallet> result = new LinkedHashMap<>();
        for (Map.Entry<ShopId, String> entry : currencyByShop.entrySet()) {
            ShopId shopId = entry.getKey();
            String currency = entry.getValue();

            Wallet wallet = walletRepository
                    .findByShopIdAndCurrencyForUpdate(
                            shopId,
                            currency
                    )
                    .orElseThrow(() -> new WalletNotFoundException(
                            shopId,
                            currency
                    ));

            result.put(shopId, wallet);
        }

        return result;
    }

    private void recordMismatchAuditSafely(
            ProcessVnpayWebhookCommand command,
            PaymentAmountMismatchException ex
    ) {
        try {
            transactionPort.executeInNewTransaction(() -> {
                paymentProviderEventPort.recordMismatchAudit(
                        new PaymentProviderEvent(
                                PROVIDER,
                                command.providerEventId(),
                                command.providerTransactionRef(),
                                ex.paymentId(),
                                command.responseCode(),
                                command.transactionStatus(),
                                ex.actual(),
                                command.payloadHash(),
                                clockPort.now(),
                                PaymentProviderEventStatus.FAILED
                        ),
                        "AMOUNT_MISMATCH"
                );
                return null;
            });
        } catch (RuntimeException auditEx) {
            log.warn("Failed to persist amount mismatch audit eventId={} paymentId={}",
                    command.providerEventId(), ex.paymentId().value());
        }
    }

    private void creditSellerPendingWallets(
            List<PaymentAllocation> allocations,
            Map<ShopId, Wallet> walletsByShop
    ) {
        Map<ShopId, Money> sellerNetAmountByShop =
                new LinkedHashMap<>();

        for (PaymentAllocation allocation : allocations) {
            sellerNetAmountByShop.merge(
                    allocation.shopId(),
                    allocation.sellerNetAmount(),
                    Money::add
            );
        }

        for (Map.Entry<ShopId, Money> entry
                : sellerNetAmountByShop.entrySet()) {

            ShopId shopId = entry.getKey();

            Money sellerNetAmount = entry.getValue();

            Wallet wallet = walletsByShop.get(shopId);

            if (wallet == null) {
                throw new IllegalStateException(
                        "Wallet not loaded for shop "
                                + shopId.value()
                );
            }

            wallet.creditPending(sellerNetAmount);

            walletRepository.save(wallet);
        }
    }

    private Map<ShopId, WalletId> walletIdsByShop(
            Map<ShopId, Wallet> walletsByShop
    ) {
        Map<ShopId, WalletId> result = new LinkedHashMap<>();

        walletsByShop.forEach(
                (shopId, wallet) ->
                        result.put(shopId, wallet.id())
        );

        return result;
    }

    private Map<OrderId, PaymentAllocationId> allocationIdsByOrder(List<PaymentOrder> orders) {
        Map<OrderId, PaymentAllocationId> result = new LinkedHashMap<>();

        for (PaymentOrder order : orders) {
            result.put(order.orderId(), idGeneratorPort.nextPaymentAllocationId());
        }

        return result;
    }

    private List<ShopId> distinctShopIds(List<PaymentOrder> orders) {
        return orders.stream()
                .map(PaymentOrder::shopId)
                .distinct()
                .toList();
    }

    private Money totalShippingFee(List<PaymentOrder> orders) {
        return orders.stream()
                .map(PaymentOrder::shippingFee)
                .reduce(
                        Money.vnd(0),
                        Money::add
                );
    }

    private void ensureAmountMatches(Payment payment, Money webhookAmount) {
        if (!payment.amount().equals(webhookAmount)) {
            throw new PaymentAmountMismatchException(
                    payment.id(),
                    payment.amount(),
                    webhookAmount
            );
        }
    }

    private boolean isVnpaySuccess(ProcessVnpayWebhookCommand command) {
        return VNPAY_SUCCESS_CODE.equals(command.responseCode())
                && VNPAY_SUCCESS_CODE.equals(command.transactionStatus());
    }

    private String vnpayFailureCode(ProcessVnpayWebhookCommand command) {
        return "VNPAY_" + command.responseCode() + "_" + command.transactionStatus();
    }
}
