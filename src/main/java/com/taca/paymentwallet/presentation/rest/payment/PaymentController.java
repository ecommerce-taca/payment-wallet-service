package com.taca.paymentwallet.presentation.rest.payment;

import com.taca.paymentwallet.application.command.CreatePaymentCommand;
import com.taca.paymentwallet.application.command.CreatePaymentOrderCommand;
import com.taca.paymentwallet.application.command.ProcessVnpayWebhookCommand;
import com.taca.paymentwallet.application.port.out.RefundRepositoryPort;
import com.taca.paymentwallet.application.exception.RefundNotFoundException;
import com.taca.paymentwallet.domain.valueobject.RefundId;
import com.taca.paymentwallet.application.service.VoidCodPaymentService;
import com.taca.paymentwallet.application.command.RequestRefundCommand;
import com.taca.paymentwallet.application.exception.InvalidPaymentRequestException;
import com.taca.paymentwallet.application.port.in.CreatePaymentUseCase;
import com.taca.paymentwallet.application.port.in.GetPaymentUseCase;
import com.taca.paymentwallet.application.port.in.ProcessVnpayWebhookUseCase;
import com.taca.paymentwallet.application.port.in.RequestRefundUseCase;
import com.taca.paymentwallet.application.query.GetPaymentQuery;
import com.taca.paymentwallet.application.result.CreatePaymentResult;
import com.taca.paymentwallet.application.result.GetPaymentResult;
import com.taca.paymentwallet.application.result.ProcessVnpayWebhookResult;
import com.taca.paymentwallet.application.result.RequestRefundResult;
import com.taca.paymentwallet.application.security.InternalCallerPolicy;
import com.taca.paymentwallet.presentation.rest.ApiMeta;
import com.taca.paymentwallet.presentation.rest.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.taca.paymentwallet.application.exception.InvalidVnpaySignatureException;
import com.taca.paymentwallet.application.exception.PaymentAmountMismatchException;
import com.taca.paymentwallet.application.exception.PaymentAttemptNotFoundException;
import com.taca.paymentwallet.application.exception.PaymentNotFoundException;
import com.taca.paymentwallet.application.result.WebhookProcessingAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final CreatePaymentUseCase createPaymentUseCase;

    private final ProcessVnpayWebhookUseCase processVnpayWebhookUseCase;

    private final InternalCallerPolicy internalCallerPolicy;

    private final GetPaymentUseCase getPaymentUseCase;

    private final RequestRefundUseCase requestRefundUseCase;
    private final RefundRepositoryPort refundRepository;
    private final VoidCodPaymentService voidCodPaymentService;

    private final RefundRestMapper refundRestMapper = new RefundRestMapper();

    public PaymentController(
            CreatePaymentUseCase createPaymentUseCase,
            ProcessVnpayWebhookUseCase processVnpayWebhookUseCase,
            InternalCallerPolicy internalCallerPolicy,
            GetPaymentUseCase getPaymentUseCase,
            RequestRefundUseCase requestRefundUseCase,
            RefundRepositoryPort refundRepository,
            VoidCodPaymentService voidCodPaymentService
    ) {
        this.createPaymentUseCase = Objects.requireNonNull(createPaymentUseCase);
        this.processVnpayWebhookUseCase = Objects.requireNonNull(processVnpayWebhookUseCase);
        this.internalCallerPolicy = Objects.requireNonNull(internalCallerPolicy);
        this.getPaymentUseCase = Objects.requireNonNull(getPaymentUseCase);
        this.requestRefundUseCase = Objects.requireNonNull(requestRefundUseCase);
        this.refundRepository = Objects.requireNonNull(refundRepository);
        this.voidCodPaymentService = Objects.requireNonNull(voidCodPaymentService);
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CreatePaymentData>> createPayment(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader("X-Request-ID") String requestId,
            @Valid @RequestBody CreatePaymentRequest request,
            HttpServletRequest httpServletRequest
    ) {
        requireHeaderValue(idempotencyKey, "Idempotency-Key");
        requireHeaderValue(requestId, "X-Request-ID");

        internalCallerPolicy.requireOrderCommerce();

        CreatePaymentCommand command = toCommand(
                request,
                idempotencyKey,
                httpServletRequest.getRemoteAddr()
        );

        CreatePaymentResult result = createPaymentUseCase.execute(command);

        return ResponseEntity.status(HttpStatus.CREATED).body(
                new ApiResponse<>(
                        toData(result),
                        new ApiMeta(requestId.trim())
                )
        );
    }

    @GetMapping("/webhook")
    public ResponseEntity<Map<String, String>> processVnpayIpnGet(
            @RequestParam Map<String, String> params
    ) {
        if (params == null || params.isEmpty()) {
            return ResponseEntity.ok(Map.of("RspCode", "99", "Message", "Invalid Request"));
        }

        String txnRef = params.get("vnp_TxnRef");
        String responseCode = params.get("vnp_ResponseCode");
        String transactionStatus = params.get("vnp_TransactionStatus");
        if (transactionStatus == null || transactionStatus.isBlank()) {
            transactionStatus = responseCode;
        }
        String amountRaw = params.get("vnp_Amount");
        if (txnRef == null || txnRef.isBlank()
                || responseCode == null || responseCode.isBlank()
                || transactionStatus == null || transactionStatus.isBlank()
                || amountRaw == null || amountRaw.isBlank()) {
            return ResponseEntity.ok(Map.of("RspCode", "99", "Message", "Invalid Request"));
        }

        long amount;
        try {
            long minorAmount = Long.parseLong(amountRaw.trim());
            if (minorAmount <= 0 || minorAmount % 100 != 0) {
                return ResponseEntity.ok(Map.of("RspCode", "04", "Message", "Invalid Amount"));
            }
            amount = minorAmount / 100L;
            if (amount <= 0) {
                return ResponseEntity.ok(Map.of("RspCode", "04", "Message", "Invalid Amount"));
            }
        } catch (NumberFormatException | ArithmeticException ex) {
            return ResponseEntity.ok(Map.of("RspCode", "04", "Message", "Invalid Amount"));
        }

        String currency = params.get("vnp_CurrCode");
        if (currency == null || currency.isBlank()) {
            currency = "VND";
        } else {
            currency = currency.trim().toUpperCase();
            if (!"VND".equals(currency)) {
                return ResponseEntity.ok(Map.of("RspCode", "99", "Message", "Invalid Request"));
            }
        }

        String transactionNo = params.get("vnp_TransactionNo");
        String providerEventId = (transactionNo != null && !transactionNo.isBlank() && !"0".equals(transactionNo.trim()))
                ? "vnpay_" + txnRef.trim() + "_" + transactionNo.trim()
                : "vnpay_" + txnRef.trim() + "_" + params.getOrDefault("vnp_PayDate", "nopaydate").trim() + "_" + responseCode.trim();

        ProcessVnpayWebhookCommand command = new ProcessVnpayWebhookCommand(
                providerEventId,
                txnRef.trim(),
                responseCode.trim(),
                transactionStatus.trim(),
                amount,
                currency.trim(),
                computeVnpayPayloadHash(params),
                new LinkedHashMap<>(params)
        );

        try {
            ProcessVnpayWebhookResult result = processVnpayWebhookUseCase.execute(command);
            if (result.action() == WebhookProcessingAction.DUPLICATE) {
                return ResponseEntity.ok(Map.of("RspCode", "02", "Message", "Order already confirmed"));
            }
            return ResponseEntity.ok(Map.of("RspCode", "00", "Message", "Confirm Success"));
        } catch (InvalidVnpaySignatureException ex) {
            return ResponseEntity.ok(Map.of("RspCode", "97", "Message", "Invalid Checksum"));
        } catch (PaymentAttemptNotFoundException | PaymentNotFoundException ex) {
            return ResponseEntity.ok(Map.of("RspCode", "01", "Message", "Order not Found"));
        } catch (PaymentAmountMismatchException ex) {
            return ResponseEntity.ok(Map.of("RspCode", "04", "Message", "Invalid Amount"));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.ok(Map.of("RspCode", "99", "Message", "Invalid Request"));
        }
    }

    private String computeVnpayPayloadHash(Map<String, String> params) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder canonical = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (!canonical.isEmpty()) {
                canonical.append('&');
            }
            canonical.append(entry.getKey()).append('=').append(entry.getValue() == null ? "" : entry.getValue());
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    @PostMapping("/webhook")
    public ResponseEntity<ApiResponse<VnpayWebhookData>> processVnpayWebhook(
            @RequestHeader("X-Request-ID")
            String requestId,

            @Valid
            @RequestBody
            VnpayWebhookRequest request
    ) {
        ProcessVnpayWebhookCommand command =
                new ProcessVnpayWebhookCommand(
                        request.providerEventId(),
                        request.providerTransactionRef(),
                        request.responseCode(),
                        request.transactionStatus(),
                        request.amount(),
                        request.currency(),
                        request.payloadHash(),
                        request.signedPayload()
                );

        ProcessVnpayWebhookResult result =
                processVnpayWebhookUseCase.execute(
                        command
                );

        ApiResponse<VnpayWebhookData> response =
                new ApiResponse<>(
                        new VnpayWebhookData(
                                result.paymentId(),
                                result.paymentStatus(),
                                result.action().name()
                        ),
                        new ApiMeta(
                                requestId
                        )
                );

        return ResponseEntity.ok(
                response
        );
    }

    @GetMapping("/{paymentId}")
    public ResponseEntity<ApiResponse<GetPaymentData>> getPayment(
            @PathVariable String paymentId,
            @RequestHeader("X-Request-ID") String requestId
    ) {
        GetPaymentResult result =
                getPaymentUseCase.execute(
                        new GetPaymentQuery(parsePaymentId(paymentId))
                );

        return ResponseEntity.ok(
                new ApiResponse<>(
                        toData(result),
                        new ApiMeta(requestId)
                )
        );
    }

    @PostMapping("/{paymentId}/refunds")
    public ResponseEntity<ApiResponse<RequestRefundData>> requestRefund(
            @PathVariable String paymentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader("X-Request-ID") String requestId,
            @Valid @RequestBody RequestRefundRequest request
    ) {
        requireHeaderValue(idempotencyKey, "Idempotency-Key");
        requireHeaderValue(requestId, "X-Request-ID");

        internalCallerPolicy.requireOrderCommerceOrFinanceOps();

        UUID parsedPaymentId = parsePaymentId(paymentId);

        RequestRefundCommand command = refundRestMapper.toCommand(
                parsedPaymentId,
                request,
                idempotencyKey
        );

        RequestRefundResult result = requestRefundUseCase.execute(command);

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                new ApiResponse<>(
                        refundRestMapper.toData(result),
                        new ApiMeta(requestId.trim())
                )
        );
    }

    @GetMapping("/refunds/{refundId}")
    public ResponseEntity<ApiResponse<RequestRefundData>> getRefundStatus(@PathVariable UUID refundId,
            @RequestHeader("X-Request-ID") String requestId) {
        requireHeaderValue(requestId, "X-Request-ID");
        internalCallerPolicy.requireOrderCommerce();
        var refund = refundRepository.findById(new RefundId(refundId))
                .orElseThrow(() -> new RefundNotFoundException(new RefundId(refundId)));
        return ResponseEntity.ok(new ApiResponse<>(new RequestRefundData(refund.id().value(),
                refund.paymentId().value(),
                refund.orderId() == null ? null : refund.orderId().value(),
                refund.amount().amount(), refund.amount().currency(),
                refund.status().name()), new ApiMeta(requestId.trim())));
    }

    @PostMapping("/{paymentId}/cod/void")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> voidCodGroup(
            @PathVariable UUID paymentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader("X-Request-ID") String requestId) {
        requireHeaderValue(idempotencyKey, "Idempotency-Key");
        requireHeaderValue(requestId, "X-Request-ID");
        internalCallerPolicy.requireOrderCommerce();
        String status = voidCodPaymentService.voidGroup(paymentId);
        return ResponseEntity.ok(new ApiResponse<>(java.util.Map.of("payment_id", paymentId,
                "status", status), new ApiMeta(requestId.trim())));
    }

    @PostMapping("/{paymentId}/cod/orders/{orderId}/void")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> voidCodOrder(
            @PathVariable UUID paymentId, @PathVariable UUID orderId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader("X-Request-ID") String requestId) {
        requireHeaderValue(idempotencyKey, "Idempotency-Key");
        requireHeaderValue(requestId, "X-Request-ID");
        internalCallerPolicy.requireOrderCommerce();
        String status = voidCodPaymentService.voidOrder(paymentId, orderId);
        return ResponseEntity.ok(new ApiResponse<>(java.util.Map.of("payment_id", paymentId,
                "order_id", orderId, "status", status), new ApiMeta(requestId.trim())));
    }

    private UUID parsePaymentId(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new InvalidPaymentRequestException("paymentId must be a valid UUID");
        }
    }

    private void requireHeaderValue(String value, String headerName) {
        if (value == null || value.isBlank()) {
            throw new InvalidPaymentRequestException(headerName + " must not be blank");
        }
    }

    private CreatePaymentCommand toCommand(
            CreatePaymentRequest request,
            String idempotencyKey,
            String clientIp
    ) {
        return new CreatePaymentCommand(
                request.checkoutGroupId(),
                request.buyerUserId(),
                request.method(),
                request.amount(),
                request.currency(),
                idempotencyKey,
                request.orders()
                        .stream()
                        .map(
                                order ->
                                        new CreatePaymentOrderCommand(
                                                order.orderId(),
                                                order.shopId(),
                                                order.amount(),
                                                order.shippingFee()
                                        )
                        )
                        .toList(),
                clientIp
        );
    }

    private CreatePaymentData toData(
            CreatePaymentResult result
    ) {
        return new CreatePaymentData(
                result.paymentId(),
                result.checkoutGroupId(),
                result.status(),
                result.method(),
                result.amount(),
                result.currency(),
                result.paymentUrl(),
                result.expiresAt()
        );
    }

    private GetPaymentData toData(GetPaymentResult result) {
        return new GetPaymentData(
                result.paymentId(),
                result.checkoutGroupId(),
                result.status(),
                result.method(),
                result.amount(),
                result.currency(),
                result.capturedAmount(),
                result.refundedAmount(),
                result.expiresAt(),
                result.paidAt(),
                result.orders()
                        .stream()
                        .map(order ->
                                new GetPaymentOrderData(
                                        order.orderId(),
                                        order.shopId(),
                                        order.merchandiseAmount(),
                                        order.shippingFee(),
                                        order.amount()
                                )
                        )
                        .toList()
        );
    }
}

