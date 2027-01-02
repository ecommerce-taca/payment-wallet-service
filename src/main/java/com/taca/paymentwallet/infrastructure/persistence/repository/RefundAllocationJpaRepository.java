package com.taca.paymentwallet.infrastructure.persistence.repository;

import com.taca.paymentwallet.infrastructure.persistence.entity.RefundAllocationJpaEntity;
import com.taca.paymentwallet.infrastructure.persistence.projection.SellerRevenueRefundProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface RefundAllocationJpaRepository extends JpaRepository<RefundAllocationJpaEntity, UUID> {

    List<RefundAllocationJpaEntity> findByRefundId(UUID refundId);

    @Query("""
            select
                ra.paymentAllocationId as paymentAllocationId,
                coalesce(sum(ra.grossAmount), 0) as grossAmount,
                coalesce(sum(ra.commissionReversal), 0) as commissionReversal,
                coalesce(sum(ra.taxReversal), 0) as taxReversal,
                coalesce(sum(ra.sellerReversal), 0) as sellerReversal
            from RefundAllocationJpaEntity ra
            join RefundJpaEntity r on r.id = ra.refundId
            where ra.paymentAllocationId in :paymentAllocationIds
              and r.status = 'SUCCESS'
            group by ra.paymentAllocationId
            """)
    List<RefundedAllocationSumProjection> findSucceededTotalsByPaymentAllocationIds(
            @Param("paymentAllocationIds") Collection<UUID> paymentAllocationIds
    );

    interface RefundedAllocationSumProjection {
        UUID getPaymentAllocationId();
        Long getGrossAmount();
        Long getCommissionReversal();
        Long getTaxReversal();
        Long getSellerReversal();
    }

    @Query(
            value = """
                    SELECT
                        DATE(ra.created_at) AS date,
                        SUM(ra.gross_amount) AS refunded
                    FROM refund_allocations ra
                    JOIN payment_allocations pa ON pa.id = ra.payment_allocation_id
                    WHERE pa.shop_id = :shopId
                      AND ra.created_at >= :fromAt
                      AND ra.created_at < :toAt
                    GROUP BY DATE(ra.created_at)
                    ORDER BY DATE(ra.created_at)
                    """,
            nativeQuery = true
    )
    List<SellerRevenueRefundProjection> findSellerRefundedRevenueByDay(
            @Param("shopId") UUID shopId,
            @Param("fromAt") LocalDateTime fromAt,
            @Param("toAt") LocalDateTime toAt
    );
}