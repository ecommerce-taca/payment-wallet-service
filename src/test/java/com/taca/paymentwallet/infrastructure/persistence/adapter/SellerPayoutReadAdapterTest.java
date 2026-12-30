package com.taca.paymentwallet.infrastructure.persistence.adapter;

import com.taca.paymentwallet.application.port.out.SellerPayoutPage;
import com.taca.paymentwallet.domain.payout.BankAccountSnapshot;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import com.taca.paymentwallet.infrastructure.persistence.entity.PayoutJpaEntity;
import com.taca.paymentwallet.infrastructure.persistence.mapper.BankAccountSnapshotPersistenceCodec;
import com.taca.paymentwallet.infrastructure.persistence.repository.PayoutJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SellerPayoutReadAdapterTest {

    @Test
    void shouldReturnMaskedBankDetailsInsteadOfPersistedSnapshot() {
        UUID shopId = UUID.randomUUID();
        BankAccountSnapshotPersistenceCodec codec = new BankAccountSnapshotPersistenceCodec();
        String storedSnapshot = codec.encode(new BankAccountSnapshot("VCB", "PRIVATE HOLDER", "****4838"));
        PayoutJpaEntity entity = new PayoutJpaEntity();
        entity.setAmount(250_000L);
        entity.setBankAccountSnapshot(storedSnapshot);
        PayoutJpaRepository repository = mock(PayoutJpaRepository.class);
        when(repository.findByShopIdOrderByRequestedAtDescIdDesc(shopId, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(entity)));

        SellerPayoutPage result = new SellerPayoutReadAdapter(repository, codec)
                .findByShop(new ShopId(shopId), 1, 20, null);

        assertThat(result.payouts()).hasSize(1);
        assertThat(result.payouts().getFirst().bankAccountSnapshot())
                .isEqualTo("VCB ****4838")
                .isNotEqualTo(storedSnapshot);
    }
}
