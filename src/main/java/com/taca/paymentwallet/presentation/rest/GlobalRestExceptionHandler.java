package com.taca.paymentwallet.presentation.rest;

import com.taca.paymentwallet.application.exception.*;
import com.taca.paymentwallet.domain.payment.InvalidPaymentStateException;
import com.taca.paymentwallet.domain.refund.RefundLimitExceededException;
import com.taca.paymentwallet.domain.settlement.InvalidSettlementStateException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.UUID;

@RestControllerAdvice
public class GlobalRestExceptionHandler {

    private static final String REQUEST_ID_HEADER =
            "X-Request-ID";

    @ExceptionHandler(
            InvalidVnpaySignatureException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleInvalidVnpaySignature(
            InvalidVnpaySignatureException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "INVALID_VNPAY_SIGNATURE",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            PaymentAmountMismatchException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handlePaymentAmountMismatch(
            PaymentAmountMismatchException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "PAYMENT_AMOUNT_MISMATCH",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(InvalidSettlementStateException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidSettlementState(
            InvalidSettlementStateException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "SETTLEMENT_BATCH_INVALID_STATE",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(AdminFinanceSummaryExportNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleFinanceExportNotFound(
            AdminFinanceSummaryExportNotFoundException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "FINANCE_EXPORT_NOT_FOUND",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            PaymentAttemptNotFoundException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handlePaymentAttemptNotFound(
            PaymentAttemptNotFoundException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "PAYMENT_ATTEMPT_NOT_FOUND",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler({
            PaymentNotFoundException.class,
            PaymentNotFoundByCheckoutGroupException.class
    })
    public ResponseEntity<ApiErrorResponse>
    handlePaymentNotFound(
            RuntimeException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "PAYMENT_NOT_FOUND",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(IdempotencyKeyReuseException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyKeyReuse(
            IdempotencyKeyReuseException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "PAYMENT_IDEMPOTENCY_CONFLICT",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(RefundLimitExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleRefundLimitExceeded(
            RefundLimitExceededException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "REFUND_AMOUNT_INVALID",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(InvalidPaymentStateException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPaymentState(
            InvalidPaymentStateException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "REFUND_STATE_INVALID",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(RefundNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleRefundNotFound(
            RefundNotFoundException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "REFUND_NOT_FOUND",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(RefundAmountMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleRefundAmountMismatch(
            RefundAmountMismatchException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "REFUND_AMOUNT_MISMATCH",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            RequestAlreadyProcessingException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleRequestAlreadyProcessing(
            RequestAlreadyProcessingException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.CONFLICT,
                "REQUEST_ALREADY_PROCESSING",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            UnsupportedPaymentMethodException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleUnsupportedPaymentMethod(
            UnsupportedPaymentMethodException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "UNSUPPORTED_PAYMENT_METHOD",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            MethodArgumentNotValidException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Request validation failed",
                request
        );
    }

    @ExceptionHandler(
            MissingRequestHeaderException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleMissingRequestHeader(
            MissingRequestHeaderException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "MISSING_REQUIRED_HEADER",
                "Missing required request header: "
                        + exception.getHeaderName(),
                request
        );
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingRequestParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "MISSING_REQUIRED_PARAMETER",
                "Missing required request parameter: " + exception.getParameterName(),
                request
        );
    }

    @ExceptionHandler(WalletNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleWalletNotFound(
            WalletNotFoundException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "WALLET_NOT_FOUND",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            HttpMessageNotReadableException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleMalformedBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "MALFORMED_REQUEST_BODY",
                "Malformed request body",
                request
        );
    }

    @ExceptionHandler(UnauthenticatedException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthenticated(
            UnauthenticatedException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.UNAUTHORIZED,
                "PAYMENT_UNAUTHENTICATED",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiErrorResponse> handleForbidden(
            ForbiddenException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.FORBIDDEN,
                "PAYMENT_FORBIDDEN",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(MfaRequiredException.class)
    public ResponseEntity<ApiErrorResponse> handleMfaRequired(
            MfaRequiredException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.UNAUTHORIZED,
                "AUTH_MFA_REQUIRED",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(
            IllegalArgumentException.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleIllegalArgument(
            IllegalArgumentException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST",
                safeMessage(
                        exception.getMessage(),
                        "Invalid request"
                ),
                request
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleResourceNotFound(
            NoResourceFoundException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                request
        );
    }

    @ExceptionHandler(ShopEligibilityUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleShopEligibilityUnavailable(
            ShopEligibilityUnavailableException exception, HttpServletRequest request) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "SHOP_ELIGIBILITY_UNAVAILABLE",
                exception.getMessage(), request);
    }

    @ExceptionHandler(SellerWalletRecoveryRequiredException.class)
    public ResponseEntity<ApiErrorResponse> handleWalletRecoveryRequired(
            SellerWalletRecoveryRequiredException exception, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "SELLER_WALLET_RECOVERY_REQUIRED",
                exception.getMessage(), request);
    }

    @ExceptionHandler(
            Exception.class
    )
    public ResponseEntity<ApiErrorResponse>
    handleUnexpectedException(
            Exception exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Internal server error",
                request
        );
    }

    @ExceptionHandler(SettlementBatchNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleSettlementBatchNotFound(
            SettlementBatchNotFoundException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.NOT_FOUND,
                "SETTLEMENT_BATCH_NOT_FOUND",
                exception.getMessage(),
                request
        );
    }

    @ExceptionHandler(InvalidPaymentRequestException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPaymentRequest(
            InvalidPaymentRequestException exception,
            HttpServletRequest request
    ) {
        return error(
                HttpStatus.BAD_REQUEST,
                "PAYMENT_INVALID_INPUT",
                exception.getMessage(),
                request
        );
    }

    private ResponseEntity<ApiErrorResponse> error(
            HttpStatus status,
            String code,
            String message,
            HttpServletRequest request
    ) {
        ApiErrorResponse response =
                new ApiErrorResponse(
                        new ApiError(
                                code,
                                message
                        ),
                        new ApiMeta(
                                requestId(
                                        request
                                )
                        )
                );

        return ResponseEntity
                .status(
                        status
                )
                .body(
                        response
                );
    }

    private String requestId(
            HttpServletRequest request
    ) {
        String requestId =
                request.getHeader(
                        REQUEST_ID_HEADER
                );

        if (requestId == null
                || requestId.isBlank()) {
            return UUID.randomUUID()
                    .toString();
        }

        return requestId.trim();
    }

    private String safeMessage(
            String message,
            String fallback
    ) {
        if (message == null
                || message.isBlank()) {
            return fallback;
        }

        return message;
    }
}
