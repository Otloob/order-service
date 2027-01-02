package com.outloob.order_service.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;

/**
 * Same response format as the handler in common-module, plus a stable
 * {@code code} that clients can rely on.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(OrderNotFoundException ex, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Resource Not Found",
                ex.getMessage(), List.of(), request);
    }

    @ExceptionHandler(RestaurantNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleRestaurantNotFound(
            RestaurantNotFoundException ex, HttpServletRequest request) {
        return respond(HttpStatus.NOT_FOUND, "RESTAURANT_NOT_FOUND", "Resource Not Found",
                ex.getMessage(), List.of(), request);
    }

    @ExceptionHandler(RestaurantServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleRestaurantServiceUnavailable(
            RestaurantServiceUnavailableException ex, HttpServletRequest request) {
        return respond(HttpStatus.SERVICE_UNAVAILABLE, "RESTAURANT_SERVICE_UNAVAILABLE", "Service Unavailable",
                ex.getMessage(), List.of(), request);
    }

    /** The customer can fix the cart, so the code and reason from cart-service are passed on. */
    @ExceptionHandler(CartNotReadyForCheckoutException.class)
    public ResponseEntity<ProblemDetail> handleCartNotReady(
            CartNotReadyForCheckoutException ex, HttpServletRequest request) {
        ResponseEntity<ProblemDetail> response = respond(HttpStatus.UNPROCESSABLE_CONTENT, ex.getCode(),
                "Cart Not Ready", ex.getMessage(), List.of(), request);
        if (ex.getReason() != null) {
            response.getBody().setProperty("reason", ex.getReason());
        }
        return response;
    }

    @ExceptionHandler(CartServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleCartServiceUnavailable(
            CartServiceUnavailableException ex, HttpServletRequest request) {
        return respond(HttpStatus.SERVICE_UNAVAILABLE, "CART_SERVICE_UNAVAILABLE", "Service Unavailable",
                ex.getMessage(), List.of(), request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(
            MissingRequestHeaderException ex, HttpServletRequest request) {
        if ("X-User-Id".equalsIgnoreCase(ex.getHeaderName())) {
            return respond(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Unauthorized",
                    "Authentication is required", List.of(), request);
        }
        return handleOther(ex, request);
    }

    @ExceptionHandler(IllegalOrderTransitionException.class)
    public ResponseEntity<ProblemDetail> handleIllegalTransition(
            IllegalOrderTransitionException ex, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, "ILLEGAL_ORDER_TRANSITION", "Conflict",
                ex.getMessage(), List.of(), request);
    }

    /** Two requests changed the same order at the same time; this one lost. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleConcurrentUpdate(
            OptimisticLockingFailureException ex, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, "ORDER_CHANGED_CONCURRENTLY", "Conflict",
                "The order was changed by another request. Reload it and try again", List.of(), request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataConflict(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation", ex);
        return respond(HttpStatus.CONFLICT, "DATA_CONFLICT", "Data Conflict",
                "The request conflicts with existing data", List.of(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<ErrorDetail> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();
        return validationFailed(errors, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {
        List<ErrorDetail> errors = ex.getConstraintViolations().stream()
                .map(violation -> new ErrorDetail(
                        violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        return validationFailed(errors, request);
    }

    /** Constraints on request parameters, such as page and size. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleParameterValidation(
            HandlerMethodValidationException ex, HttpServletRequest request) {
        List<ErrorDetail> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new ErrorDetail(
                                result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();
        return validationFailed(errors, request);
    }

    /** For example an order id that is not a UUID, or an unknown status. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return validationFailed(List.of(new ErrorDetail(ex.getName(), "Invalid value")), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableBody(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Bad Request",
                "Request body is missing or malformed", List.of(), request);
    }

    /** Keeps the status of Spring MVC errors; anything else is a 500 without internal details. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleOther(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.resolve(errorResponse.getStatusCode().value());
            if (status != null) {
                String detail = errorResponse.getBody().getDetail();
                return respond(status, status.name(), status.getReasonPhrase(),
                        detail == null ? status.getReasonPhrase() : detail, List.of(), request);
            }
        }
        log.error("Request failed: method={} path={}", request.getMethod(), request.getRequestURI(), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Internal Server Error",
                "An unexpected error occurred", List.of(), request);
    }

    private ResponseEntity<ProblemDetail> validationFailed(List<ErrorDetail> errors, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation Failed",
                "Request validation failed", errors, request);
    }

    private ResponseEntity<ProblemDetail> respond(HttpStatus status, String code, String title, String detail,
                                                  List<ErrorDetail> errors, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("path", request.getRequestURI());

        String traceId = traceId(request);
        if (traceId != null) {
            problem.setProperty("traceId", traceId);
        }
        if (!errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return ResponseEntity.status(status).body(problem);
    }

    private static String traceId(HttpServletRequest request) {
        String traceId = MDC.get("traceId");
        if (traceId == null || traceId.isBlank()) {
            traceId = request.getHeader("X-Trace-Id");
        }
        return traceId == null || traceId.isBlank() ? null : traceId;
    }
}
