package com.taca.paymentwallet.infrastructure.persistence.adapter;

import com.taca.paymentwallet.application.port.out.SellerPayoutPage;
import com.taca.paymentwallet.application.port.out.SellerPayoutReadPort;
import com.taca.paymentwallet.application.port.out.SellerPayoutView;
import com.taca.paymentwallet.domain.payout.BankAccountSnapshot;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import com.taca.paymentwallet.infrastructure.persistence.entity.PayoutJpaEntity;
import com.taca.paymentwallet.infrastructure.persistence.mapper.BankAccountSnapshotPersistenceCodec;
import com.taca.paymentwallet.infrastructure.persistence.mapper.PersistenceTimeMapper;
import com.taca.paymentwallet.infrastructure.persistence.repository.PayoutJpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.util.Objects;

public class SellerPayoutReadAdapter implements SellerPayoutReadPort {

    private final PayoutJpaRepository repository;
    private final BankAccountSnapshotPersistenceCodec snapshotCodec;

    public SellerPayoutReadAdapter(
            PayoutJpaRepository repository,
            BankAccountSnapshotPersistenceCodec snapshotCodec
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.snapshotCodec = Objects.requireNonNull(snapshotCodec);
    }

    @Override
    public SellerPayoutPage findByShop(
            ShopId shopId,
            int page,
            int size,
            String status
    ) {
        Objects.requireNonNull(shopId, "shopId must not be null");

        PageRequest pageable = PageRequest.of(page - 1, size);
        Page<PayoutJpaEntity> result = (status == null || status.isBlank())
                ? repository.findByShopIdOrderByRequestedAtDescIdDesc(shopId.value(), pageable)
                : repository.findByShopIdAndStatusOrderByRequestedAtDescIdDesc(shopId.value(), status, pageable);

        return new SellerPayoutPage(
                result.getContent().stream().map(this::toView).toList(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    private SellerPayoutView toView(PayoutJpaEntity entity) {
        BankAccountSnapshot snapshot = snapshotCodec.decode(entity.getBankAccountSnapshot());
        String digits = snapshot.maskedAccountNumber().replaceAll("[^0-9]", "");
        String suffix = digits.length() >= 4 ? digits.substring(digits.length() - 4) : "";
        return new SellerPayoutView(
                entity.getId(),
                entity.getWalletId(),
                entity.getShopId(),
                entity.getAmount(),
                entity.getCurrency(),
                entity.getStatus(),
                snapshot.bankCode() + " ****" + suffix,
                entity.getProvider(),
                entity.getProviderRef(),
                entity.getFailureCode(),
                PersistenceTimeMapper.toInstant(entity.getRequestedAt()),
                PersistenceTimeMapper.toInstant(entity.getCompletedAt())
        );
    }
}
