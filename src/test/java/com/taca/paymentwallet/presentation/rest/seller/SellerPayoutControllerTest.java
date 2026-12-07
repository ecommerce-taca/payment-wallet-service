package com.taca.paymentwallet.presentation.rest.seller;

import com.taca.paymentwallet.application.exception.ForbiddenException;
import com.taca.paymentwallet.application.exception.UnauthenticatedException;
import com.taca.paymentwallet.application.port.in.GetSellerPayoutsUseCase;
import com.taca.paymentwallet.application.query.GetSellerPayoutsQuery;
import com.taca.paymentwallet.application.result.GetSellerPayoutItemResult;
import com.taca.paymentwallet.application.result.GetSellerPayoutsResult;
import com.taca.paymentwallet.application.security.SellerAccessPolicy;
import com.taca.paymentwallet.presentation.rest.GlobalRestExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SellerPayoutControllerTest {

    private GetSellerPayoutsUseCase getSellerPayoutsUseCase;
    private SellerAccessPolicy sellerAccessPolicy;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        getSellerPayoutsUseCase = mock(GetSellerPayoutsUseCase.class);
        sellerAccessPolicy = mock(SellerAccessPolicy.class);

        SellerPayoutController controller = new SellerPayoutController(
                getSellerPayoutsUseCase,
                sellerAccessPolicy
        );

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalRestExceptionHandler())
                .build();
    }

    @Test
    void shouldReturnSellerPayoutsWhenDataExists() throws Exception {
        UUID shopId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        UUID payoutId = UUID.randomUUID();

        when(sellerAccessPolicy.requireSellerShopId()).thenReturn(shopId);
        when(getSellerPayoutsUseCase.execute(any())).thenReturn(
                new GetSellerPayoutsResult(
                        List.of(
                                new GetSellerPayoutItemResult(
                                        payoutId,
                                        walletId,
                                        shopId,
                                        500_000,
                                        "VND",
                                        "SUCCESS",
                                        "VCB ****4838",
                                        "BANK_TRANSFER",
                                        "BANK-REF-001",
                                        null,
                                        Instant.parse("2026-12-01T02:00:00Z"),
                                        Instant.parse("2026-12-01T02:05:00Z")
                                )
                        ),
                        1,
                        20,
                        1,
                        1
                )
        );

        mockMvc.perform(
                        get("/api/v1/seller/payouts")
                                .param("page", "1")
                                .param("size", "20")
                                .header("X-Request-ID", "req-payout-001")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].payout_id").value(payoutId.toString()))
                .andExpect(jsonPath("$.data[0].wallet_id").value(walletId.toString()))
                .andExpect(jsonPath("$.data[0].shop_id").value(shopId.toString()))
                .andExpect(jsonPath("$.data[0].amount").value(500_000))
                .andExpect(jsonPath("$.data[0].currency").value("VND"))
                .andExpect(jsonPath("$.data[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.meta.request_id").value("req-payout-001"))
                .andExpect(jsonPath("$.meta.page").value(1))
                .andExpect(jsonPath("$.meta.size").value(20))
                .andExpect(jsonPath("$.meta.total").value(1))
                .andExpect(jsonPath("$.meta.total_pages").value(1));
    }

    @Test
    void shouldReturnEmptyListWhenShopHasNoPayouts() throws Exception {
        UUID shopId = UUID.randomUUID();

        when(sellerAccessPolicy.requireSellerShopId()).thenReturn(shopId);
        when(getSellerPayoutsUseCase.execute(any())).thenReturn(
                new GetSellerPayoutsResult(List.of(), 2, 10, 0, 0)
        );

        mockMvc.perform(
                        get("/api/v1/seller/payouts")
                                .param("page", "2")
                                .param("size", "10")
                                .header("X-Request-ID", "req-payout-empty")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.meta.page").value(2))
                .andExpect(jsonPath("$.meta.size").value(10))
                .andExpect(jsonPath("$.meta.total").value(0))
                .andExpect(jsonPath("$.meta.total_pages").value(0));

        ArgumentCaptor<GetSellerPayoutsQuery> captor = ArgumentCaptor.forClass(GetSellerPayoutsQuery.class);
        verify(getSellerPayoutsUseCase).execute(captor.capture());
        assertThat(captor.getValue().shopId()).isEqualTo(shopId);
        assertThat(captor.getValue().page()).isEqualTo(2);
        assertThat(captor.getValue().size()).isEqualTo(10);
    }

    @Test
    void shouldRejectUnauthenticatedRequest() throws Exception {
        when(sellerAccessPolicy.requireSellerShopId())
                .thenThrow(new UnauthenticatedException());

        mockMvc.perform(
                        get("/api/v1/seller/payouts")
                                .header("X-Request-ID", "req-payout-unauth")
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_UNAUTHENTICATED"));

        verifyNoInteractions(getSellerPayoutsUseCase);
    }

    @Test
    void shouldRejectForbiddenShopAccess() throws Exception {
        when(sellerAccessPolicy.requireSellerShopId())
                .thenThrow(new ForbiddenException());

        mockMvc.perform(
                        get("/api/v1/seller/payouts")
                                .header("X-Request-ID", "req-payout-forbidden")
                )
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_FORBIDDEN"));

        verifyNoInteractions(getSellerPayoutsUseCase);
    }
}
