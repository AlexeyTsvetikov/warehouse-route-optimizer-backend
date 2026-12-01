package ru.tsvetikov.warehouse.router.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Validation failed"),
    INVALID_SORT_FIELD(HttpStatus.BAD_REQUEST, "Invalid sort field"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),
    CONFLICT(HttpStatus.CONFLICT, "Resource conflict"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error"),

    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "Category not found"),
    CATEGORY_NAME_BLANK(HttpStatus.BAD_REQUEST, "Category name must not be blank"),
    CATEGORY_NAME_DUPLICATE(HttpStatus.CONFLICT, "Category with this name already exists"),
    CATEGORY_ALREADY_DELETED(HttpStatus.CONFLICT, "Category is already deleted"),
    CATEGORY_ALREADY_ACTIVE(HttpStatus.CONFLICT, "Category is already active");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
