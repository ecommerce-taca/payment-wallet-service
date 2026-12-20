package com.taca.paymentwallet.presentation.web;

import com.taca.paymentwallet.application.security.InternalCallerContextHolder;
import com.taca.paymentwallet.application.security.InternalService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class OrderInternalCallerFilterTest {
    @Test
    void validTokenGrantsOrderIdentityOnlyForRequestLifetime() throws Exception {
        var filter = new OrderInternalCallerFilter("shared-secret");
        var request = new MockHttpServletRequest();
        request.addHeader("X-Internal-Service-Token", "shared-secret");
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                assertThat(InternalCallerContextHolder.current()).hasValueSatisfying(
                        context -> assertThat(context.service()).isEqualTo(InternalService.ORDER_COMMERCE)));
        assertThat(InternalCallerContextHolder.current()).isEmpty();
    }

    @Test
    void wrongOrUnconfiguredTokenNeverGrantsOrderIdentity() throws Exception {
        var request = new MockHttpServletRequest();
        request.addHeader("X-Internal-Service-Token", "wrong");
        new OrderInternalCallerFilter("shared-secret").doFilter(request, new MockHttpServletResponse(),
                (req, res) -> assertThat(InternalCallerContextHolder.current()).isEmpty());
        request = new MockHttpServletRequest();
        request.addHeader("X-Internal-Service-Token", "anything");
        new OrderInternalCallerFilter("").doFilter(request, new MockHttpServletResponse(),
                (req, res) -> assertThat(InternalCallerContextHolder.current()).isEmpty());
        assertThat(InternalCallerContextHolder.current()).isEmpty();
    }
}
