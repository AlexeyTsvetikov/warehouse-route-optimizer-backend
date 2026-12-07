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
    CATEGORY_ALREADY_ACTIVE(HttpStatus.CONFLICT, "Category is already active"),

    LOCATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Location not found"),
    LOCATION_CODE_BLANK(HttpStatus.BAD_REQUEST, "Location code must not be blank"),
    LOCATION_CODE_DUPLICATE(HttpStatus.CONFLICT, "Location with this code already exists"),
    LOCATION_ALREADY_DELETED(HttpStatus.CONFLICT, "Location is already deleted"),
    LOCATION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "Location is already active"),

    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "Product not found"),
    PRODUCT_SKU_BLANK(HttpStatus.BAD_REQUEST, "Product sku must not be blank"),
    PRODUCT_SKU_DUPLICATE(HttpStatus.CONFLICT, "Product with this sku already exists"),
    PRODUCT_ALREADY_DELETED(HttpStatus.CONFLICT, "Product is already deleted"),
    PRODUCT_ALREADY_ACTIVE(HttpStatus.CONFLICT, "Product is already active"),

    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "User not found"),
    USER_USERNAME_BLANK(HttpStatus.BAD_REQUEST, "Username must not be blank"),
    USER_USERNAME_DUPLICATE(HttpStatus.CONFLICT, "User with this username already exists"),
    USER_ALREADY_DELETED(HttpStatus.CONFLICT, "User is already deleted"),
    USER_ALREADY_ACTIVE(HttpStatus.CONFLICT, "User is already active"),
    USER_INVALID_OLD_PASSWORD(HttpStatus.CONFLICT, "Invalid old password");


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
