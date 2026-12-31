package com.taca.paymentwallet.infrastructure.messaging.kafka.shop;

import com.taca.paymentwallet.domain.valueobject.ShopId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.UUID;

public class ShopApprovalEventParser {
    private final ObjectMapper mapper;

    public ShopApprovalEventParser(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public record Approval(String eventId, ShopId shopId) {}

    public Optional<Approval> parse(String value) {
        try {
            JsonNode root = mapper.readTree(value);
            String type = requiredText(root, "event_type");
            if (!"shop.kyc.approved".equals(type)) {
                return Optional.empty();
            }
            JsonNode version = root.get("schema_version");
            if (version == null || !version.isIntegralNumber() || version.asInt() != 1) {
                throw new IllegalArgumentException("Unsupported shop approval schema");
            }
            JsonNode payload = root.get("payload");
            if (payload == null || !payload.isObject()
                    || !"APPROVED".equals(requiredText(payload, "kyc_status"))) {
                throw new IllegalArgumentException("Invalid shop approval payload");
            }
            String id = requiredText(payload, "shop_id");
            UUID uuid = UUID.fromString(id);
            if (!uuid.toString().equalsIgnoreCase(id)) {
                throw new IllegalArgumentException("Invalid shop UUID");
            }
            return Optional.of(new Approval(requiredText(root, "event_id"), new ShopId(uuid)));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid shop event", exception);
        }
    }

    private String requiredText(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.asText().trim();
    }
}
