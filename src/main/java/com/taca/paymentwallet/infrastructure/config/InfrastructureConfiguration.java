package com.taca.paymentwallet.infrastructure.config;

import com.taca.paymentwallet.application.port.out.*;
import com.taca.paymentwallet.application.observability.HttpRequestObservation;
import com.taca.paymentwallet.application.observability.W3cTraceContext;
import com.taca.paymentwallet.domain.finance.AllocationCalculator;
import com.taca.paymentwallet.domain.finance.RefundAllocationCalculator;
import com.taca.paymentwallet.domain.wallet.LedgerPostingFactory;
import com.taca.paymentwallet.infrastructure.crypto.Sha256PaymentUrlHashAdapter;
import com.taca.paymentwallet.infrastructure.crypto.Sha256RequestHashAdapter;
import com.taca.paymentwallet.infrastructure.export.TemporaryAdminFinanceSummaryExportStorageAdapter;
import com.taca.paymentwallet.infrastructure.health.KafkaReadinessHealthIndicator;
import com.taca.paymentwallet.infrastructure.health.OutboxBacklogHealthIndicator;
import com.taca.paymentwallet.infrastructure.health.VnpayReadinessHealthIndicator;
import com.taca.paymentwallet.infrastructure.id.UuidV7IdGeneratorAdapter;
import com.taca.paymentwallet.infrastructure.messaging.kafka.*;
import com.taca.paymentwallet.infrastructure.messaging.kafka.shipment.ShipmentEventParser;
import com.taca.paymentwallet.infrastructure.observability.MicrometerBusinessMetricsAdapter;
import com.taca.paymentwallet.infrastructure.observability.MicrometerOperationMetricsAdapter;
import com.taca.paymentwallet.infrastructure.persistence.adapter.*;
import com.taca.paymentwallet.infrastructure.persistence.audit.AuditLogPersistenceSupport;
import com.taca.paymentwallet.infrastructure.persistence.mapper.*;
import com.taca.paymentwallet.infrastructure.persistence.repository.*;
import com.taca.paymentwallet.infrastructure.persistence.support.PersistenceUuidGenerator;
import com.taca.paymentwallet.infrastructure.serialization.JacksonCreatePaymentResultPayloadAdapter;
import com.taca.paymentwallet.infrastructure.serialization.JacksonRequestPayoutResultPayloadAdapter;
import com.taca.paymentwallet.infrastructure.serialization.JacksonRequestRefundResultPayloadAdapter;
import com.taca.paymentwallet.infrastructure.time.SystemClockAdapter;
import com.taca.paymentwallet.infrastructure.transaction.SpringTransactionAdapter;
import com.taca.paymentwallet.infrastructure.vnpay.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.admin.AdminClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties({
        VnpayProperties.class,
        KafkaTopicProperties.class,
        OutboxPublisherProperties.class,
        OutboxHealthProperties.class,
        OutboxCleanupProperties.class,
        KafkaTopicProvisioningProperties.class,
        KafkaHealthProperties.class
})
public class InfrastructureConfiguration {

    @Bean
    ClockPort clockPort() {
        return new SystemClockAdapter();
    }

    @Bean
    PersistenceUuidGenerator persistenceUuidGenerator() {
        return new PersistenceUuidGenerator();
    }

    @Bean
    IdGeneratorPort idGeneratorPort(
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new UuidV7IdGeneratorAdapter(
                clockPort,
                uuidGenerator
        );
    }

    @Bean
    RequestHashPort requestHashPort(
            ObjectMapper objectMapper
    ) {
        return new Sha256RequestHashAdapter(
                objectMapper
        );
    }

    @Bean
    CreatePaymentResultPayloadPort
    createPaymentResultPayloadPort(
            ObjectMapper objectMapper
    ) {
        return new JacksonCreatePaymentResultPayloadAdapter(
                objectMapper
        );
    }

    @Bean
    RequestRefundResultPayloadPort
    requestRefundResultPayloadPort(
            ObjectMapper objectMapper
    ) {
        return new JacksonRequestRefundResultPayloadAdapter(
                objectMapper
        );
    }

    @Bean
    RequestPayoutResultPayloadPort
    requestPayoutResultPayloadPort(
            ObjectMapper objectMapper
    ) {
        return new JacksonRequestPayoutResultPayloadAdapter(
                objectMapper
        );
    }

    @Bean
    PaymentUrlHashPort paymentUrlHashPort() {
        return new Sha256PaymentUrlHashAdapter();
    }

    @Bean
    TransactionPort transactionPort(
            PlatformTransactionManager transactionManager
    ) {
        return new SpringTransactionAdapter(
                transactionManager
        );
    }

    @Bean
    VnpaySigner vnpaySigner() {
        return new VnpaySigner();
    }

    @Bean
    VnpayGatewayPort vnpayGatewayPort(
            VnpayProperties properties,
            VnpaySigner signer,
            ClockPort clockPort,
            VnpayConfigurationValidator configurationValidator
    ) {
        return new VnpayGatewayAdapter(
                properties,
                signer,
                clockPort,
                configurationValidator
        );
    }

    @Bean
    VnpayWebhookVerifierPort vnpayWebhookVerifierPort(
            VnpayProperties properties,
            VnpaySigner signer,
            VnpayConfigurationValidator configurationValidator
    ) {
        return new VnpayWebhookVerifierAdapter(
                properties,
                signer,
                configurationValidator
        );
    }

    @Bean
    AllocationCalculator allocationCalculator() {
        return new AllocationCalculator();
    }

    @Bean
    RefundAllocationCalculator refundAllocationCalculator() {
        return new RefundAllocationCalculator();
    }

    @Bean
    LedgerPostingFactory ledgerPostingFactory() {
        return new LedgerPostingFactory();
    }

    @Bean
    PaymentPersistenceMapper paymentPersistenceMapper() {
        return new PaymentPersistenceMapper();
    }

    @Bean
    PaymentAttemptPersistenceMapper paymentAttemptPersistenceMapper() {
        return new PaymentAttemptPersistenceMapper();
    }

    @Bean
    PaymentAllocationPersistenceMapper
    paymentAllocationPersistenceMapper() {
        return new PaymentAllocationPersistenceMapper();
    }

    @Bean
    WalletPersistenceMapper walletPersistenceMapper() {
        return new WalletPersistenceMapper();
    }

    @Bean
    LedgerPostingPersistenceMapper
    ledgerPostingPersistenceMapper() {
        return new LedgerPostingPersistenceMapper();
    }

    @Bean
    RefundPersistenceMapper refundPersistenceMapper() {
        return new RefundPersistenceMapper();
    }

    @Bean
    RefundAllocationPersistenceMapper
    refundAllocationPersistenceMapper() {
        return new RefundAllocationPersistenceMapper();
    }

    @Bean
    BankAccountSnapshotPersistenceCodec
    bankAccountSnapshotPersistenceCodec() {
        return new BankAccountSnapshotPersistenceCodec();
    }

    @Bean
    PayoutPersistenceMapper payoutPersistenceMapper(
            BankAccountSnapshotPersistenceCodec codec
    ) {
        return new PayoutPersistenceMapper(codec);
    }

    @Bean
    SettlementPersistenceMapper
    settlementPersistenceMapper() {
        return new SettlementPersistenceMapper();
    }

    @Bean
    PaymentRepositoryPort paymentRepositoryPort(
            PaymentJpaRepository paymentRepository,
            PaymentOrderJpaRepository orderRepository,
            PaymentPersistenceMapper mapper,
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new PaymentRepositoryAdapter(
                paymentRepository,
                orderRepository,
                mapper,
                clockPort,
                uuidGenerator
        );
    }

    @Bean
    PaymentAttemptRepositoryPort
    paymentAttemptRepositoryPort(
            PaymentAttemptJpaRepository repository,
            PaymentAttemptPersistenceMapper mapper,
            ClockPort clockPort
    ) {
        return new PaymentAttemptRepositoryAdapter(
                repository,
                mapper,
                clockPort
        );
    }

    @Bean
    PaymentProviderEventPort paymentProviderEventPort(
            PaymentEventJpaRepository repository,
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new PaymentProviderEventAdapter(
                repository,
                clockPort,
                uuidGenerator
        );
    }

    @Bean
    PaymentAllocationRepositoryPort
    paymentAllocationRepositoryPort(
            PaymentAllocationJpaRepository repository,
            PaymentAllocationPersistenceMapper mapper,
            ClockPort clockPort
    ) {
        return new PaymentAllocationRepositoryAdapter(
                repository,
                mapper,
                clockPort
        );
    }

    @Bean
    WalletRepositoryPort walletRepositoryPort(
            WalletJpaRepository repository,
            WalletPersistenceMapper mapper,
            ClockPort clockPort
    ) {
        return new WalletRepositoryAdapter(
                repository,
                mapper,
                clockPort
        );
    }

    @Bean
    SellerWalletReadPort sellerWalletReadPort(
            WalletJpaRepository repository
    ) {
        return new SellerWalletReadAdapter(repository);
    }

    @Bean
    LedgerPostingRepositoryPort
    ledgerPostingRepositoryPort(
            LedgerPostingJpaRepository postingRepository,
            LedgerEntryJpaRepository entryRepository,
            LedgerPostingPersistenceMapper mapper,
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new LedgerPostingRepositoryAdapter(
                postingRepository,
                entryRepository,
                mapper,
                clockPort,
                uuidGenerator
        );
    }

    @Bean
    SellerLedgerReadPort sellerLedgerReadPort(
            LedgerEntryJpaRepository ledgerEntryRepository
    ) {
        return new SellerLedgerReadAdapter(ledgerEntryRepository);
    }

    @Bean
    SellerPayoutReadPort sellerPayoutReadPort(
            PayoutJpaRepository payoutRepository,
            BankAccountSnapshotPersistenceCodec snapshotCodec
    ) {
        return new SellerPayoutReadAdapter(payoutRepository, snapshotCodec);
    }

    @Bean
    LedgerAccountLookupPort ledgerAccountLookupPort(
            LedgerAccountJpaRepository ledgerAccountRepository,
            PaymentAllocationJpaRepository allocationRepository,
            SettlementLineJpaRepository settlementLineRepository
    ) {
        return new LedgerAccountLookupAdapter(
                ledgerAccountRepository,
                allocationRepository,
                settlementLineRepository
        );
    }

    @Bean
    FeePolicyPort feePolicyPort(
            FeeConfigJpaRepository feeRepository,
            TaxConfigJpaRepository taxRepository,
            ClockPort clockPort
    ) {
        return new FeePolicyPersistenceAdapter(
                feeRepository,
                taxRepository,
                clockPort
        );
    }

    @Bean
    IdempotencyPort idempotencyPort(
            IdempotencyKeyJpaRepository repository,
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new IdempotencyPersistenceAdapter(
                repository,
                clockPort,
                uuidGenerator,
                Duration.ofHours(24)
        );
    }

    @Bean
    OutboxPort outboxPort(
            OutboxEventJpaRepository repository,
            ObjectMapper objectMapper
    ) {
        return new OutboxPersistenceAdapter(
                repository,
                objectMapper
        );
    }

    @Bean
    OutboxPublishingPort outboxPublishingPort(OutboxEventJpaRepository repository) {
        return new OutboxPublishingPersistenceAdapter(repository);
    }

    @Bean
    KafkaTopicRouter kafkaTopicRouter(KafkaTopicProperties properties) {
        return new KafkaTopicRouter(properties);
    }
    
    @Bean
    KafkaDeadLetterHeaderMapper kafkaDeadLetterHeaderMapper(
            ObjectMapper objectMapper
    ) {
        return new KafkaDeadLetterHeaderMapper(objectMapper);
    }

    @Bean
    OutboxMessagePublisherPort outboxMessagePublisherPort(
            KafkaTemplate<String, String> kafkaTemplate,
            KafkaTopicRouter topicRouter,
            KafkaHeaderMapper headerMapper,
            OutboxPublisherObservation observation,
            OutboxPublisherProperties properties
    ) {
        return new KafkaOutboxMessagePublisherAdapter(
                kafkaTemplate,
                topicRouter,
                headerMapper,
                observation,
                properties.sendTimeoutMs()
        );
    }

    @Bean
    KafkaHeaderMapper kafkaHeaderMapper(
            ObjectMapper objectMapper
    ) {
        return new KafkaHeaderMapper(objectMapper);
    }

    @Bean
    InboxEventPort inboxEventPort(
            InboxEventJpaRepository repository,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new InboxEventAdapter(
                repository,
                uuidGenerator
        );
    }

    @Bean
    RefundRepositoryPort refundRepositoryPort(
            RefundJpaRepository repository,
            RefundPersistenceMapper mapper,
            ClockPort clockPort
    ) {
        return new RefundRepositoryAdapter(
                repository,
                mapper,
                clockPort
        );
    }

    @Bean
    RefundAllocationRepositoryPort
    refundAllocationRepositoryPort(
            RefundAllocationJpaRepository repository,
            RefundAllocationPersistenceMapper mapper,
            ClockPort clockPort,
            PersistenceUuidGenerator uuidGenerator
    ) {
        return new RefundAllocationRepositoryAdapter(
                repository,
                mapper,
                clockPort,
                uuidGenerator
        );
    }

    @Bean
    PayoutRepositoryPort payoutRepositoryPort(
            PayoutJpaRepository repository,
            PayoutPersistenceMapper mapper,
            ClockPort clockPort
    ) {
        return new PayoutRepositoryAdapter(
                repository,
                mapper,
                clockPort
        );
    }

    @Bean
    SettlementRepositoryPort settlementRepositoryPort(
            SettlementBatchJpaRepository batchRepository,
            SettlementBatchItemJpaRepository itemRepository,
            SettlementLineJpaRepository lineRepository,
            SettlementPersistenceMapper mapper,
            ClockPort clockPort
    ) {
        return new SettlementRepositoryAdapter(
                batchRepository,
                itemRepository,
                lineRepository,
                mapper,
                clockPort
        );
    }

    @Bean
    OutboxDeadLetterPort outboxDeadLetterPort(
            OutboxEventJpaRepository repository
    ) {
        return new OutboxDeadLetterPersistenceAdapter(repository);
    }

    @Bean
    DeadLetterPublisherPort deadLetterPublisherPort(
            KafkaTemplate<String, String> kafkaTemplate,
            KafkaTopicProperties properties,
            ObjectMapper objectMapper,
            KafkaDeadLetterHeaderMapper headerMapper,
            OutboxPublisherObservation observation,
            OutboxPublisherProperties publisherProperties
    ) {
        return new KafkaDeadLetterPublisherAdapter(
                kafkaTemplate,
                properties,
                objectMapper,
                headerMapper,
                observation,
                publisherProperties.sendTimeoutMs()
        );
    }

    @Bean
    ShipmentEventParser shipmentEventParser(
            ObjectMapper objectMapper
    ) {
        return new ShipmentEventParser(objectMapper);
    }

    @Bean
    OutboxPublisherObservation outboxPublisherObservation(
            MeterRegistry meterRegistry
    ) {
        return new OutboxPublisherObservation(
                meterRegistry
        );
    }

    @Bean
    OutboxBacklogHealthIndicator outboxBacklogHealthIndicator(
            OutboxEventJpaRepository repository,
            OutboxMessagePublisherPort publisherPort,
            ClockPort clockPort,
            OutboxHealthProperties properties,
            OutboxOperationalObservation observation
    ) {
        return new OutboxBacklogHealthIndicator(
                repository,
                publisherPort,
                clockPort,
                properties,
                observation
        );
    }

    @Bean
    OutboxCleanupPort outboxCleanupPort(
            OutboxEventJpaRepository repository
    ) {
        return new OutboxCleanupPersistenceAdapter(
                repository
        );
    }

    @Bean
    KafkaProducerSafetyGuard kafkaProducerSafetyGuard(
            KafkaProperties kafkaProperties,
            OutboxPublisherProperties outboxProperties
    ) {
        return new KafkaProducerSafetyGuard(
                kafkaProperties
                        .getProducer()
                        .buildProperties(),
                outboxProperties.sendTimeoutMs()
        );
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(
            prefix = "app.kafka.health",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true
    )
    AdminClient kafkaAdminClient(
            KafkaProperties kafkaProperties
    ) {
        return AdminClient.create(
                kafkaProperties.buildAdminProperties()
        );
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "app.kafka.health",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true
    )
    KafkaTopicNamesClient kafkaTopicNamesClient(
            AdminClient adminClient
    ) {
        return new AdminClientKafkaTopicNamesClient(
                adminClient
        );
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "app.kafka.health",
            name = "enabled",
            havingValue = "false"
    )
    KafkaTopicNamesClient disabledKafkaTopicNamesClient() {
        return timeout -> java.util.Set.of();
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "app.kafka.provisioning",
            name = "enabled",
            havingValue = "true"
    )
    KafkaTopicProvisioningGuard kafkaTopicProvisioningGuard(
            KafkaTopicProperties topicProperties,
            KafkaTopicProvisioningProperties properties,
            KafkaTopicNamesClient topicNamesClient
    ) {
        return new KafkaTopicProvisioningGuard(
                topicProperties,
                properties,
                topicNamesClient
        );
    }

    @Bean
    KafkaReadinessHealthIndicator kafkaReadinessHealthIndicator(
            KafkaTopicNamesClient topicNamesClient,
            KafkaTopicProperties topicProperties,
            KafkaHealthProperties properties
    ) {
        return new KafkaReadinessHealthIndicator(
                topicNamesClient,
                topicProperties,
                properties
        );
    }

    @Bean
    VnpayConfigurationValidator vnpayConfigurationValidator() {
        return new VnpayConfigurationValidator();
    }

    @Bean
    VnpayReadinessHealthIndicator vnpayReadinessHealthIndicator(
            VnpayProperties properties,
            VnpayConfigurationValidator validator
    ) {
        return new VnpayReadinessHealthIndicator(
                properties,
                validator
        );
    }

    @Bean
    SellerRevenueReadPort sellerRevenueReadPort(
            PaymentAllocationJpaRepository allocationRepository,
            RefundAllocationJpaRepository refundAllocationRepository
    ) {
        return new SellerRevenueReadAdapter(
                allocationRepository,
                refundAllocationRepository
        );
    }

    @Bean
    AdminFeeConfigReadPort adminFeeConfigReadPort(
            FeeConfigJpaRepository repository
    ) {
        return new AdminFeeConfigReadAdapter(repository);
    }

    @Bean
    AdminFeeConfigWritePort adminFeeConfigWritePort(
            FeeConfigJpaRepository repository,
            PersistenceUuidGenerator uuidGenerator,
            ClockPort clockPort
    ) {
        return new AdminFeeConfigWriteAdapter(
                repository,
                uuidGenerator,
                clockPort
        );
    }

    @Bean
    AuditLogPersistenceSupport auditLogPersistenceSupport(
            AuditLogJpaRepository repository,
            PersistenceUuidGenerator uuidGenerator,
            ObjectMapper objectMapper
    ) {
        return new AuditLogPersistenceSupport(
                repository,
                uuidGenerator,
                objectMapper
        );
    }

    @Bean
    AdminAuditPort adminAuditPort(
            AuditLogPersistenceSupport support
    ) {
        return new AdminAuditAdapter(support);
    }

    @Bean
    AdminTaxConfigReadPort adminTaxConfigReadPort(
            TaxConfigJpaRepository repository
    ) {
        return new AdminTaxConfigReadAdapter(repository);
    }

    @Bean
    AdminTaxConfigWritePort adminTaxConfigWritePort(
            TaxConfigJpaRepository repository,
            PersistenceUuidGenerator uuidGenerator,
            ClockPort clockPort
    ) {
        return new AdminTaxConfigWriteAdapter(
                repository,
                uuidGenerator,
                clockPort
        );
    }

    @Bean
    AdminSettlementReadPort adminSettlementReadPort(
            SettlementBatchJpaRepository batchRepository,
            SettlementBatchItemJpaRepository itemRepository,
            SettlementLineJpaRepository lineRepository
    ) {
        return new AdminSettlementReadAdapter(
                batchRepository,
                itemRepository,
                lineRepository
        );
    }

    @Bean
    AdminPaymentReconciliationReadPort adminPaymentReconciliationReadPort(
            AdminPaymentReconciliationJpaRepository repository,
            ClockPort clockPort
    ) {
        return new AdminPaymentReconciliationReadAdapter(
                repository,
                clockPort
        );
    }

    @Bean
    AdminFinanceSummaryReadPort adminFinanceSummaryReadPort(
            AdminFinanceSummaryJpaRepository repository,
            ClockPort clockPort
    ) {
        return new AdminFinanceSummaryReadAdapter(
                repository,
                clockPort
        );
    }

    @Bean
    TemporaryAdminFinanceSummaryExportStorageAdapter adminFinanceSummaryExportStorage(
            ClockPort clockPort
    ) {
        return new TemporaryAdminFinanceSummaryExportStorageAdapter(clockPort);
    }

    @Bean
    OperationMetricsPort operationMetricsPort(
            MeterRegistry meterRegistry
    ) {
        return new MicrometerOperationMetricsAdapter(
                meterRegistry
        );
    }

    @Bean
    OutboxOperationalObservation outboxOperationalObservation(
            MeterRegistry meterRegistry
    ) {
        return new OutboxOperationalObservation(
                meterRegistry
        );
    }

    @Bean
    HttpRequestObservation httpRequestObservation(
            MeterRegistry meterRegistry
    ) {
        return new HttpRequestObservation(meterRegistry);
    }

    @Bean
    W3cTraceContext w3cTraceContext() {
        return new W3cTraceContext();
    }

    @Bean
    BusinessMetricsPort businessMetricsPort(
            MeterRegistry meterRegistry
    ) {
        return new MicrometerBusinessMetricsAdapter(meterRegistry);
    }
}
