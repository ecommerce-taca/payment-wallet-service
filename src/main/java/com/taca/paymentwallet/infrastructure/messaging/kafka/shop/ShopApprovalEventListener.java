package com.taca.paymentwallet.infrastructure.messaging.kafka.shop;

import com.taca.paymentwallet.application.service.ProvisionSellerWalletService;
import com.taca.paymentwallet.infrastructure.messaging.kafka.KafkaInboxProcessor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(prefix = "app.kafka.listeners", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ShopApprovalEventListener {
    private final ShopApprovalEventParser parser;
    private final KafkaInboxProcessor inbox;
    private final ProvisionSellerWalletService provisioning;

    public ShopApprovalEventListener(ObjectMapper mapper, KafkaInboxProcessor inbox,
                                     ProvisionSellerWalletService provisioning) {
        this.parser = new ShopApprovalEventParser(mapper);
        this.inbox = inbox;
        this.provisioning = provisioning;
    }

    @KafkaListener(topics = "${app.kafka.topics.shop-events}",
            groupId = "${app.kafka.shop-consumer-group:payment-wallet-shop-provisioning}")
    public void consume(ConsumerRecord<String, String> record) {
        parser.parse(record.value()).ifPresent(event ->
                inbox.process("payment-wallet-shop-provisioning", "auth-user-service",
                        "shop.kyc.approved", record, event.eventId(), () -> {
                            provisioning.ensure(event.shopId());
                            return null;
                        }));
    }
}
