package com.taca.paymentwallet.infrastructure.persistence.adapter;

import com.taca.paymentwallet.application.port.out.ClockPort;
import com.taca.paymentwallet.application.port.out.RefundAllocationRepositoryPort;
import com.taca.paymentwallet.domain.refund.RefundAllocation;
import com.taca.paymentwallet.domain.valueobject.Money;
import com.taca.paymentwallet.domain.valueobject.PaymentAllocationId;
import com.taca.paymentwallet.domain.valueobject.RefundId;
import com.taca.paymentwallet.infrastructure.persistence.entity.RefundAllocationJpaEntity;
import com.taca.paymentwallet.infrastructure.persistence.mapper.PersistenceTimeMapper;
import com.taca.paymentwallet.infrastructure.persistence.mapper.RefundAllocationPersistenceMapper;
import com.taca.paymentwallet.infrastructure.persistence.repository.RefundAllocationJpaRepository;
import com.taca.paymentwallet.infrastructure.persistence.support.PersistenceUuidGenerator;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class RefundAllocationRepositoryAdapter
        implements RefundAllocationRepositoryPort {

    private final RefundAllocationJpaRepository repository;
    private final RefundAllocationPersistenceMapper mapper;
    private final ClockPort clockPort;
    private final PersistenceUuidGenerator uuidGenerator;

    public RefundAllocationRepositoryAdapter(
            RefundAllocationJpaRepository repository,
            RefundAllocationPersistenceMapper mapper,
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        this.repository =
                Objects.requireNonNull(repository);

        this.mapper =
                Objects.requireNonNull(mapper);

        this.clockPort =
                Objects.requireNonNull(clockPort);

        this.uuidGenerator =
                Objects.requireNonNull(uuidGenerator);
    }

    @Override
    public void saveAll(
            RefundId refundId,
            List<RefundAllocation> refundAllocations
    ) {
        Objects.requireNonNull(
                refundId,
                "refundId must not be null"
        );

        Objects.requireNonNull(
                refundAllocations,
                "refundAllocations must not be null"
        );

        if (refundAllocations.isEmpty()) {
            return;
        }

        Instant now =
                clockPort.now();

        LocalDateTime createdAt =
                PersistenceTimeMapper
                        .toLocalDateTime(now);

        List<RefundAllocationJpaEntity> entities =
                refundAllocations.stream()
                        .map(allocation ->
                                mapper.toEntity(
                                        refundId,
                                        allocation,
                                        uuidGenerator.next(now),
                                        createdAt
                                )
                        )
                        .toList();

        repository.saveAll(entities);
    }

    @Override
    public Map<PaymentAllocationId, RefundAllocation> findRefundedTotalsByPaymentAllocationIds(
            Collection<PaymentAllocationId> paymentAllocationIds
    ) {
        if (paymentAllocationIds == null || paymentAllocationIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = paymentAllocationIds.stream()
                .map(PaymentAllocationId::value)
                .distinct()
                .toList();
        Map<PaymentAllocationId, RefundAllocation> result = new LinkedHashMap<>();
        for (RefundAllocationJpaRepository.RefundedAllocationSumProjection row
                : repository.findSucceededTotalsByPaymentAllocationIds(ids)) {
            long gross = row.getGrossAmount() == null ? 0L : row.getGrossAmount();
            if (gross <= 0) {
                continue;
            }
            PaymentAllocationId allocId = new PaymentAllocationId(row.getPaymentAllocationId());
            result.put(allocId, new RefundAllocation(
                    allocId,
                    Money.vnd(gross),
                    Money.vnd(row.getCommissionReversal() == null ? 0L : row.getCommissionReversal()),
                    Money.vnd(row.getTaxReversal() == null ? 0L : row.getTaxReversal()),
                    Money.vnd(row.getSellerReversal() == null ? 0L : row.getSellerReversal())
            ));
        }
        return result;
    }
}