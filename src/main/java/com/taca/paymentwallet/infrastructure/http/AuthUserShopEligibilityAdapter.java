package com.taca.paymentwallet.infrastructure.http;

import com.taca.paymentwallet.application.exception.ShopEligibilityUnavailableException;
import com.taca.paymentwallet.application.port.out.ShopEligibilityPort;
import com.taca.paymentwallet.domain.valueobject.ShopId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
public class AuthUserShopEligibilityAdapter implements ShopEligibilityPort {
    private final String baseUrl;
    private final String token;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public AuthUserShopEligibilityAdapter(
            @Value("${app.auth-user.base-url:}") String baseUrl,
            @Value("${app.auth-user.internal-token:}") String token, ObjectMapper mapper) {
        this.baseUrl = baseUrl;
        this.token = token;
        this.mapper = mapper;
    }

    @Override
    public boolean isApprovedAndActive(ShopId shopId) {
        if (baseUrl == null || baseUrl.isBlank() || token == null || token.isBlank()) {
            throw new ShopEligibilityUnavailableException();
        }
        try {
            URI uri = URI.create(baseUrl.replaceAll("/+$", "")
                    + "/api/v1/internal/shops/" + shopId.value() + "/snapshot");
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3))
                    .header("X-Internal-Service-Token", token).GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                return false;
            }
            if (response.statusCode() != 200) {
                throw new ShopEligibilityUnavailableException();
            }
            JsonNode data = mapper.readTree(response.body()).get("data");
            if (data == null || !shopId.value().toString().equalsIgnoreCase(data.path("shop_id").asText())) {
                throw new ShopEligibilityUnavailableException();
            }
            return "ACTIVE".equals(data.path("status").asText())
                    && "APPROVED".equals(data.path("kyc_status").asText());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ShopEligibilityUnavailableException(exception);
        } catch (ShopEligibilityUnavailableException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ShopEligibilityUnavailableException(exception);
        }
    }
}
