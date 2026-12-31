package com.taca.paymentwallet.infrastructure.http;

import com.sun.net.httpserver.HttpServer;
import com.taca.paymentwallet.application.exception.ShopEligibilityUnavailableException;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AuthUserShopEligibilityAdapterTest {
    @Test
    void verifiesSnapshotIdentityAndFailsClosedOnErrors() throws Exception {
        ShopId shop = new ShopId(UUID.randomUUID());
        AtomicInteger status = new AtomicInteger(200);
        AtomicReference<String> body = new AtomicReference<>("""
                {"data":{"shop_id":"%s","status":"ACTIVE","kyc_status":"APPROVED"}}
                """.formatted(shop.value()));
        AtomicReference<String> token = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/internal/shops/" + shop.value() + "/snapshot", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
            byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), bytes.length);
            try (var stream = exchange.getResponseBody()) { stream.write(bytes); }
        });
        server.start();
        try {
            var adapter = new AuthUserShopEligibilityAdapter(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "test-token", new ObjectMapper());
            assertTrue(adapter.isApprovedAndActive(shop));
            assertEquals("test-token", token.get());
            body.set("{\"data\":{\"shop_id\":\"" + shop.value()
                    + "\",\"status\":\"SUSPENDED\",\"kyc_status\":\"APPROVED\"}}");
            assertFalse(adapter.isApprovedAndActive(shop));
            body.set("{\"data\":{\"shop_id\":\"" + UUID.randomUUID() + "\"}}");
            assertThrows(ShopEligibilityUnavailableException.class, () -> adapter.isApprovedAndActive(shop));
            status.set(404);
            assertFalse(adapter.isApprovedAndActive(shop));
            status.set(401);
            assertThrows(ShopEligibilityUnavailableException.class, () -> adapter.isApprovedAndActive(shop));
        } finally {
            server.stop(0);
        }
    }
}
