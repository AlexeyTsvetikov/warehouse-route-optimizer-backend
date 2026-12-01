package ru.tsvetikov.warehouse.router.exception;

import lombok.Getter;

import java.io.Serial;
import java.util.Objects;

@Getter
public class BusinessException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public BusinessException(ErrorCode code) {
        this(code, null, null);
    }

    public BusinessException(ErrorCode code, String message) {
        this(code, message, null);
    }

    public BusinessException(ErrorCode code, String message, Throwable cause) {
        super(resolveMessage(code, message), cause);
        this.code = code;
    }

    private static String resolveMessage(ErrorCode code, String message) {
        Objects.requireNonNull(code, "ErrorCode must not be null");
        return (message != null && !message.isBlank()) ? message : code.defaultMessage();
    }
}
