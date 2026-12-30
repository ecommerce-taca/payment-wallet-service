package com.taca.paymentwallet.infrastructure.config;

import com.taca.paymentwallet.application.port.in.RequestPayoutUseCase;
import com.taca.paymentwallet.presentation.rest.seller.SellerPayoutController;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class PayoutContractGateTest {

    @Test
    void shouldNotProductionWireRequestPayoutUseCase() {
        boolean requestPayoutBeanExists = Arrays.stream(
                        ApplicationConfiguration.class.getDeclaredMethods()
                )
                .filter(method -> method.isAnnotationPresent(Bean.class))
                .map(Method::getReturnType)
                .anyMatch(RequestPayoutUseCase.class::isAssignableFrom);

        assertThat(requestPayoutBeanExists).isFalse();
    }

    @Test
    void shouldExposeOnlyReadOperationsForSellerPayouts() {
        RequestMapping controllerMapping = AnnotatedElementUtils.findMergedAnnotation(
                SellerPayoutController.class, RequestMapping.class
        );
        assertThat(controllerMapping).isNotNull();
        assertThat(controllerMapping.value()).containsExactly("/api/v1/seller");

        Method[] mappedMethods = Arrays.stream(SellerPayoutController.class.getDeclaredMethods())
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                .toArray(Method[]::new);
        assertThat(mappedMethods).isNotEmpty();
        for (Method method : mappedMethods) {
            GetMapping getMapping = AnnotatedElementUtils.findMergedAnnotation(method, GetMapping.class);
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            assertThat(getMapping).as("Only GET is allowed for seller payouts").isNotNull();
            assertThat(mapping.method()).containsExactly(RequestMethod.GET);
            assertThat(getMapping.value()).containsExactly("/payouts");
        }
    }
}
