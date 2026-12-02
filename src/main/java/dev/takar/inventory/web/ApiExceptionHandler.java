package dev.takar.inventory.web;

import dev.takar.inventory.domain.AlertNotFoundException;
import dev.takar.inventory.domain.AuthenticationFailedException;
import dev.takar.inventory.domain.IdempotencyConflictException;
import dev.takar.inventory.domain.InsufficientStockException;
import dev.takar.inventory.domain.InvalidCursorException;
import dev.takar.inventory.domain.ItemInactiveException;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.LabelLimitExceededException;
import dev.takar.inventory.domain.OpnameConflictException;
import dev.takar.inventory.domain.OpnameException;
import dev.takar.inventory.domain.OpnameNotFoundException;
import dev.takar.inventory.domain.SkuAlreadyExistsException;
import dev.takar.inventory.domain.SkuPrefixAlreadyExistsException;
import dev.takar.inventory.domain.SkuPrefixInactiveException;
import dev.takar.inventory.domain.SkuPrefixNotFoundException;
import dev.takar.inventory.domain.UnitAlreadyExistsException;
import dev.takar.inventory.domain.UnitNotFoundException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public record FieldViolation(String field, String message) {}

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex) {
        List<FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new FieldViolation(fe.getField(), fe.getDefaultMessage()))
                .toList();
        ProblemDetail pd = problem(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more request fields are invalid.");
        pd.setProperty("errors", errors);
        return respond(pd);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleMethodValidation(HandlerMethodValidationException ex) {
        ProblemDetail pd = problem(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more request parameters are invalid.");
        return respond(pd);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException ex) {
        return respond(
                problem(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Validation failed", ex.getMessage()));
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    public ResponseEntity<ProblemDetail> handleAuthFailed(AuthenticationFailedException ex) {
        return respond(problem(
                HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication failed", "Invalid username or password."));
    }

    @ExceptionHandler(InvalidCursorException.class)
    public ResponseEntity<ProblemDetail> handleInvalidCursor(InvalidCursorException ex) {
        return respond(problem(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INVALID_CURSOR",
                "Invalid pagination cursor",
                "The supplied pagination cursor is malformed or expired."));
    }

    @ExceptionHandler(LabelLimitExceededException.class)
    public ResponseEntity<ProblemDetail> handleLabelLimitExceeded(LabelLimitExceededException ex) {
        ProblemDetail pd = problem(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "LABEL_LIMIT_EXCEEDED",
                "Label limit exceeded",
                "Requested " + ex.requested() + " labels exceeds the maximum of " + ex.maxAllowed() + " per request.");
        pd.setProperty("requested", ex.requested());
        pd.setProperty("maxAllowed", ex.maxAllowed());
        return respond(pd);
    }

    @ExceptionHandler(ItemNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleItemNotFound(ItemNotFoundException ex) {
        return respond(problem(
                HttpStatus.NOT_FOUND,
                "ITEM_NOT_FOUND",
                "Item not found",
                "No item exists with id " + ex.itemId() + "."));
    }

    @ExceptionHandler(AlertNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleAlertNotFound(AlertNotFoundException ex) {
        return respond(problem(
                HttpStatus.NOT_FOUND,
                "ALERT_NOT_FOUND",
                "Alert not found",
                "No low-stock alert exists with id " + ex.alertId() + "."));
    }

    @ExceptionHandler(OpnameNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleOpnameNotFound(OpnameNotFoundException ex) {
        return respond(problem(
                HttpStatus.NOT_FOUND,
                "OPNAME_NOT_FOUND",
                "Opname session not found",
                "No opname session exists with id " + ex.sessionId() + "."));
    }

    @ExceptionHandler(SkuPrefixNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleSkuPrefixNotFound(SkuPrefixNotFoundException ex) {
        return respond(problem(
                HttpStatus.NOT_FOUND,
                "SKU_PREFIX_NOT_FOUND",
                "SKU prefix not found",
                "No SKU prefix exists with id " + ex.prefixId() + "."));
    }

    @ExceptionHandler(SkuPrefixAlreadyExistsException.class)
    public ResponseEntity<ProblemDetail> handleSkuPrefixExists(SkuPrefixAlreadyExistsException ex) {
        return respond(problem(
                HttpStatus.CONFLICT,
                "SKU_PREFIX_ALREADY_EXISTS",
                "SKU prefix already exists",
                "A SKU prefix with code '" + ex.code() + "' already exists."));
    }

    @ExceptionHandler(SkuPrefixInactiveException.class)
    public ResponseEntity<ProblemDetail> handleSkuPrefixInactive(SkuPrefixInactiveException ex) {
        return respond(problem(
                HttpStatus.CONFLICT,
                "SKU_PREFIX_INACTIVE",
                "SKU prefix is inactive",
                "SKU prefix " + ex.prefixId() + " is inactive and cannot generate new SKUs."));
    }

    @ExceptionHandler(UnitNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleUnitNotFound(UnitNotFoundException ex) {
        return respond(problem(
                HttpStatus.NOT_FOUND,
                "UNIT_NOT_FOUND",
                "Unit not found",
                "No unit exists with id " + ex.unitId() + "."));
    }

    @ExceptionHandler(UnitAlreadyExistsException.class)
    public ResponseEntity<ProblemDetail> handleUnitExists(UnitAlreadyExistsException ex) {
        return respond(problem(
                HttpStatus.CONFLICT,
                "UNIT_ALREADY_EXISTS",
                "Unit already exists",
                "A unit with code '" + ex.code() + "' already exists."));
    }

    @ExceptionHandler(SkuAlreadyExistsException.class)
    public ResponseEntity<ProblemDetail> handleSkuExists(SkuAlreadyExistsException ex) {
        return respond(problem(
                HttpStatus.CONFLICT,
                "SKU_ALREADY_EXISTS",
                "SKU already exists",
                "An item with SKU '" + ex.sku() + "' already exists."));
    }

    @ExceptionHandler(ItemInactiveException.class)
    public ResponseEntity<ProblemDetail> handleItemInactive(ItemInactiveException ex) {
        return respond(problem(
                HttpStatus.CONFLICT,
                "ITEM_INACTIVE",
                "Item is inactive",
                "Item " + ex.itemId() + " is inactive and cannot accept stock movements or counts."));
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<ProblemDetail> handleInsufficientStock(InsufficientStockException ex) {
        ProblemDetail pd = problem(
                HttpStatus.CONFLICT,
                "INSUFFICIENT_STOCK",
                "Insufficient stock",
                "Requested quantity (" + ex.requested() + ") exceeds available stock (" + ex.available() + ").");
        pd.setProperty("available", ex.available());
        pd.setProperty("requested", ex.requested());
        return respond(pd);
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ProblemDetail> handleIdempotencyConflict(IdempotencyConflictException ex) {
        return respond(problem(
                HttpStatus.CONFLICT,
                "IDEMPOTENCY_KEY_REUSED",
                "Idempotency key reused",
                "This Idempotency-Key was already used for a different request payload."));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(MissingRequestHeaderException ex) {
        if (MovementController.IDEMPOTENCY_KEY_HEADER.equalsIgnoreCase(ex.getHeaderName())) {
            return respond(problem(
                    HttpStatus.BAD_REQUEST,
                    "IDEMPOTENCY_KEY_REQUIRED",
                    "Idempotency-Key header is required",
                    "Provide an Idempotency-Key header (8 to 100 characters) to make stock writes retry-safe."));
        }
        return respond(problem(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Missing required header",
                "Required header '" + ex.getHeaderName() + "' is missing."));
    }

    @ExceptionHandler(OpnameConflictException.class)
    public ResponseEntity<ProblemDetail> handleOpnameConflict(OpnameConflictException ex) {
        ProblemDetail pd = problem(
                HttpStatus.CONFLICT,
                "OPNAME_CONFLICT",
                "Opname completion conflict",
                "One or more opname adjustments cannot be applied without making stock negative. Recount and retry.");
        List<Map<String, Object>> items = ex.conflicts().stream()
                .map(c -> Map.<String, Object>of(
                        "itemId", c.itemId(),
                        "variance", c.variance(),
                        "available", c.available() == null ? "unavailable" : c.available()))
                .toList();
        pd.setProperty("conflicts", items);
        return respond(pd);
    }

    @ExceptionHandler(OpnameException.class)
    public ResponseEntity<ProblemDetail> handleOpname(OpnameException ex) {
        HttpStatus status =
                "VALIDATION_FAILED".equals(ex.code()) ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.CONFLICT;
        return respond(problem(status, ex.code(), "Opname error", ex.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableJson(HttpMessageNotReadableException ex) {
        return respond(problem(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Malformed request body",
                "The request JSON is malformed, has invalid value types, or contains unknown fields."));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return respond(problem(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "VALIDATION_FAILED",
                "Invalid parameter value",
                "Parameter '" + ex.getName() + "' has an invalid value."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return respond(problem(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "UNSUPPORTED_MEDIA_TYPE",
                "Unsupported media type",
                "Use Content-Type: application/json for this endpoint."));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return respond(problem(
                HttpStatus.METHOD_NOT_ALLOWED,
                "METHOD_NOT_ALLOWED",
                "Method not allowed",
                "HTTP method " + ex.getMethod() + " is not supported for this endpoint."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(NoResourceFoundException ex) {
        return respond(
                problem(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found", "The requested path does not exist."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        log.error("Unhandled exception while processing request", ex);
        return respond(problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Internal server error",
                "An unexpected internal error occurred."));
    }

    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        pd.setProperty("code", code);
        return pd;
    }

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail pd) {
        return ResponseEntity.status(pd.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(pd);
    }
}
