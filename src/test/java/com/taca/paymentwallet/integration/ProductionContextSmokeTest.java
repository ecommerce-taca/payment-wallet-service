package com.taca.paymentwallet.integration;

import com.taca.paymentwallet.application.port.in.*;
import com.taca.paymentwallet.application.port.out.AdminFinanceSummaryExportDownloadPort;
import com.taca.paymentwallet.application.port.out.AdminFinanceSummaryExportStoragePort;
import com.taca.paymentwallet.application.port.out.OperationMetricsPort;
import com.taca.paymentwallet.application.port.out.SettlementCandidatePort;
import com.taca.paymentwallet.application.security.*;
import com.taca.paymentwallet.infrastructure.health.KafkaReadinessHealthIndicator;
import com.taca.paymentwallet.infrastructure.health.OutboxBacklogHealthIndicator;
import com.taca.paymentwallet.infrastructure.health.VnpayReadinessHealthIndicator;
import com.taca.paymentwallet.infrastructure.messaging.kafka.KafkaInboxProcessor;
import com.taca.paymentwallet.infrastructure.messaging.kafka.KafkaProducerSafetyGuard;
import com.taca.paymentwallet.infrastructure.messaging.kafka.OutboxOperationalObservation;
import com.taca.paymentwallet.presentation.web.WebhookAuthenticationBypass;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers(
        disabledWithoutDocker = true
)
class ProductionContextSmokeTest {

    @Container
    static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>(
                    "mysql:8.4"
            )
                    .withDatabaseName(
                            "paymentdb"
                    )
                    .withUsername(
                            "payment_user"
                    )
                    .withPassword(
                            "payment_password"
                    );

    @DynamicPropertySource
    static void configureDatasource(
            DynamicPropertyRegistry registry
    ) {
        registry.add(
                "spring.datasource.url",
                MYSQL::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                MYSQL::getUsername
        );

        registry.add(
                "spring.datasource.password",
                MYSQL::getPassword
        );

        registry.add(
                "vnpay.tmn-code",
                () -> "TEST_TMN"
        );

        registry.add(
                "vnpay.hash-secret",
                () -> "TEST_SECRET"
        );

        registry.add(
                "vnpay.payment-url",
                () ->
                        "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html"
        );

        registry.add(
                "vnpay.return-url",
                () ->
                        "http://localhost/payment-return"
        );

        registry.add(
                "app.outbox.publisher.enabled",
                () -> "false"
        );

        registry.add(
                "app.kafka.health.enabled",
                () -> "false"
        );

        registry.add(
                "app.kafka.topic-admin.enabled",
                () -> "false"
        );

        registry.add(
                "app.kafka.listeners.enabled",
                () -> "false"
        );
    }

    @Autowired
    private CreatePaymentUseCase createPaymentUseCase;

    @Autowired
    private ProcessVnpayWebhookUseCase processVnpayWebhookUseCase;

    @Autowired
    private RequestRefundUseCase requestRefundUseCase;

    @Autowired
    private ObjectProvider<RequestPayoutUseCase> requestPayoutUseCaseProvider;

    @Autowired
    private PublishOutboxUseCase publishOutboxUseCase;

    @Autowired
    private PublishOutboxDeadLetterUseCase publishOutboxDeadLetterUseCase;

    @Autowired
    private ObjectProvider<RunSettlementUseCase> runSettlementUseCaseProvider;

    @Autowired
    private ObjectProvider<SettlementCandidatePort> settlementCandidatePortProvider;

    @Autowired
    private KafkaInboxProcessor kafkaInboxProcessor;

    @Autowired
    private OutboxBacklogHealthIndicator outboxBacklogHealthIndicator;

    @Autowired
    private CleanupOutboxUseCase cleanupOutboxUseCase;

    @Autowired
    private KafkaProducerSafetyGuard kafkaProducerSafetyGuard;

    @Autowired
    private KafkaReadinessHealthIndicator kafkaReadinessHealthIndicator;

    @Autowired
    private VnpayReadinessHealthIndicator vnpayReadinessHealthIndicator;

    @Autowired
    private AuthenticationGuard authenticationGuard;

    @Autowired
    private AuthorizationPolicy authorizationPolicy;

    @Autowired
    private ShopScopePolicy shopScopePolicy;

    @Autowired
    private MfaStepUpPolicy mfaStepUpPolicy;

    @Autowired
    private InternalCallerPolicy internalCallerPolicy;

    @Autowired
    private WebhookAuthenticationBypass webhookAuthenticationBypass;

    @Autowired
    private RetryAdminSettlementUseCase retryAdminSettlementUseCase;

    @Autowired
    private ExportAdminFinanceSummaryUseCase exportAdminFinanceSummaryUseCase;

    @Autowired
    private DownloadAdminFinanceSummaryExportUseCase downloadAdminFinanceSummaryExportUseCase;

    @Autowired
    private AdminFinanceSummaryExportStoragePort adminFinanceSummaryExportStoragePort;

    @Autowired
    private AdminFinanceSummaryExportDownloadPort adminFinanceSummaryExportDownloadPort;

    @Autowired
    private OperationMetricsPort operationMetricsPort;

    @Autowired
    private OutboxOperationalObservation outboxOperationalObservation;

    @Test
    void shouldStartProductionContextWithoutTestConfiguration() {
        assertThat(createPaymentUseCase).isNotNull();

        assertThat(processVnpayWebhookUseCase).isNotNull();

        assertThat(requestRefundUseCase).isNotNull();

        assertThat(requestPayoutUseCaseProvider.getIfAvailable()).isNull();

        assertThat(publishOutboxUseCase).isNotNull();

        assertThat(runSettlementUseCaseProvider.getIfAvailable()).isNull();

        assertThat(settlementCandidatePortProvider.getIfAvailable()).isNull();

        assertThat(publishOutboxDeadLetterUseCase).isNotNull();

        assertThat(kafkaInboxProcessor).isNotNull();

        assertThat(outboxBacklogHealthIndicator).isNotNull();

        assertThat(cleanupOutboxUseCase).isNotNull();

        assertThat(kafkaProducerSafetyGuard).isNotNull();

        assertThat(kafkaReadinessHealthIndicator).isNotNull();

        assertThat(vnpayReadinessHealthIndicator)
                .isNotNull();

        assertThat(
                vnpayReadinessHealthIndicator.health().getStatus()
        )
                .isEqualTo(
                        org.springframework.boot.health.contributor.Status.UP
                );

        assertThat(authenticationGuard).isNotNull();

        assertThat(authorizationPolicy).isNotNull();

        assertThat(shopScopePolicy).isNotNull();

        assertThat(mfaStepUpPolicy).isNotNull();

        assertThat(internalCallerPolicy).isNotNull();

        assertThat(webhookAuthenticationBypass).isNotNull();

        assertThat(retryAdminSettlementUseCase).isNotNull();

        assertThat(exportAdminFinanceSummaryUseCase).isNotNull();

        assertThat(downloadAdminFinanceSummaryExportUseCase).isNotNull();

        assertThat(adminFinanceSummaryExportStoragePort).isNotNull();

        assertThat(adminFinanceSummaryExportDownloadPort).isNotNull();

        assertThat(operationMetricsPort).isNotNull();

        assertThat(outboxOperationalObservation).isNotNull();
    }
}
