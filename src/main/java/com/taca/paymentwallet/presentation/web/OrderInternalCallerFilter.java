package com.taca.paymentwallet.presentation.web;

import com.taca.paymentwallet.application.security.InternalCallerContext;
import com.taca.paymentwallet.application.security.InternalCallerContextHolder;
import com.taca.paymentwallet.application.security.InternalService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class OrderInternalCallerFilter extends OncePerRequestFilter {
    private final byte[] expected;

    public OrderInternalCallerFilter(@Value("${PAYMENT_ORDER_INTERNAL_TOKEN:}") String token) {
        expected = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String supplied = request.getHeader("X-Internal-Service-Token");
        if (expected.length > 0 && supplied != null && MessageDigest.isEqual(expected,
                supplied.getBytes(StandardCharsets.UTF_8))) {
            InternalCallerContextHolder.set(new InternalCallerContext(InternalService.ORDER_COMMERCE));
        }
        try { chain.doFilter(request, response); }
        finally { InternalCallerContextHolder.clear(); }
    }
}
