package ru.tsvetikov.warehouse.router.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice(basePackages = "ru.tsvetikov.warehouse.router.controllers")
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException ex) {
        ErrorCode code = ex.getCode();
        log.error("Business error: code={}, message={}", code, ex.getMessage());
        return build(code, ex.getMessage());
    }

    /**
     * Legacy — удалить после миграции всех сервисов на BusinessException.
     */
    @ExceptionHandler(AppException.class)
    public ProblemDetail handleApp(AppException ex) {
        log.error("Legacy AppException: status={}, message={}", ex.getStatus(), ex.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        pd.setTitle("ERROR");
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingParams(MissingServletRequestParameterException ex) {
        String parameter = ex.getParameterName();
        log.warn("Missing required parameter: {}", parameter);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                String.format("Missing required parameter: %s", parameter));
        pd.setTitle(ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("code", ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleMismatchType(MethodArgumentTypeMismatchException ex) {
        String parameter = ex.getParameter().getParameterName();
        log.warn("Type mismatch for parameter: {}", parameter);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                String.format("Wrong data type for parameter: %s", parameter));
        pd.setTitle(ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("code", ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleBeanValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fe.getField(),
                    fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "invalid");
        }
        log.warn("Validation failed: {}", errors);

        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Validation failed for one or more fields");
        pd.setTitle(ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("code", ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("errors", errors);
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ProblemDetail handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        Map<String, String> errors = new LinkedHashMap<>();

        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            String paramName = result.getMethodParameter().getParameterName();

            if (!result.getResolvableErrors().isEmpty()) {
                MessageSourceResolvable error = result.getResolvableErrors().getFirst();
                errors.put(paramName, error.getDefaultMessage());
            }
        }

        log.warn("Request parameter validation failed: {}", errors);

        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Validation failed for one or more request parameters");
        pd.setTitle(ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("code", ErrorCode.VALIDATION_FAILED.name());
        pd.setProperty("errors", errors);
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ProblemDetail handleInvalidSort(PropertyReferenceException ex) {
        log.warn("Invalid sort field: {}", ex.getPropertyName());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                String.format("Unknown sort field: %s", ex.getPropertyName()));
        pd.setTitle(ErrorCode.INVALID_SORT_FIELD.name());
        pd.setProperty("code", ErrorCode.INVALID_SORT_FIELD.name());
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex) {
        log.error("Database constraint violation", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Data conflicts with existing records");
        pd.setTitle(ErrorCode.CONFLICT.name());
        pd.setProperty("code", ErrorCode.CONFLICT.name());
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error");
        pd.setTitle(ErrorCode.INTERNAL_ERROR.name());
        pd.setProperty("code", ErrorCode.INTERNAL_ERROR.name());
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    private ProblemDetail build(ErrorCode code, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(code.status(), detail);
        pd.setTitle(code.name());
        pd.setProperty("code", code.name());
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }
}