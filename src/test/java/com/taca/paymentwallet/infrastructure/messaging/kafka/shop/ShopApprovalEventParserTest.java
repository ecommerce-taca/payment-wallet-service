package com.taca.paymentwallet.infrastructure.messaging.kafka.shop;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShopApprovalEventParserTest {
    private final ShopApprovalEventParser parser = new ShopApprovalEventParser(new ObjectMapper());

    @Test
    void acceptsApprovedShopAndIgnoresOtherEvents() {
        UUID id = UUID.randomUUID();
        String event = """
                {"event_id":"event-1","event_type":"shop.kyc.approved","schema_version":1,
                 "payload":{"shop_id":"%s","kyc_status":"APPROVED"}}
                """.formatted(id);
        assertEquals(id, parser.parse(event).orElseThrow().shopId().value());
        assertTrue(parser.parse("{\"event_type\":\"shop.updated\"}").isEmpty());
    }

    @Test
    void rejectsInvalidApproval() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse("""
                {"event_id":"event-1","event_type":"shop.kyc.approved","schema_version":1,
                 "payload":{"shop_id":"bad","kyc_status":"APPROVED"}}
                """));
    }
}
