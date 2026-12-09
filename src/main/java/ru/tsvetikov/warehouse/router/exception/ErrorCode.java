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
    USER_INVALID_OLD_PASSWORD(HttpStatus.CONFLICT, "Invalid old password"),

    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Order not found"),
    ORDER_NUMBER_GENERATION_FAILED(HttpStatus.CONFLICT, "Failed to generate unique order number"),
    ORDER_CANNOT_BE_UPDATED(HttpStatus.BAD_REQUEST, "Order cannot be updated in current status"),
    ORDER_CANNOT_BE_DELETED(HttpStatus.BAD_REQUEST, "Order cannot be deleted in current status"),
    ORDER_CANNOT_BE_MODIFIED(HttpStatus.BAD_REQUEST, "Order cannot be modified in current status"),
    ORDER_EMPTY(HttpStatus.BAD_REQUEST, "Cannot process empty order"),
    ORDER_WRONG_STATUS(HttpStatus.BAD_REQUEST, "Order has wrong status for this action"),
    ORDER_NOT_INBOUND(HttpStatus.BAD_REQUEST, "This operation is only for INBOUND orders"),
    ORDER_TASKS_NOT_COMPLETED(HttpStatus.BAD_REQUEST, "Not all warehouse tasks are completed"),
    ORDER_ALREADY_CANCELLED(HttpStatus.BAD_REQUEST, "Order is already cancelled"),

    ORDER_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "Order item not found"),
    ORDER_ITEM_DUPLICATE(HttpStatus.CONFLICT, "Product already exists in this order"),
    ORDER_ITEM_WRONG_ORDER(HttpStatus.BAD_REQUEST, "Order item belongs to a different order"),
    ORDER_ITEM_INVALID_QUANTITY(HttpStatus.BAD_REQUEST, "Invalid quantity"),
    ORDER_ITEM_QUANTITY_EXCEEDS(HttpStatus.BAD_REQUEST, "Quantity cannot exceed ordered"),

    STOCK_NOT_FOUND(HttpStatus.NOT_FOUND, "Stock not found"),
    STOCK_INVALID_QUANTITY(HttpStatus.BAD_REQUEST, "Quantity must be positive"),
    STOCK_INSUFFICIENT_AVAILABLE(HttpStatus.CONFLICT, "Not enough available stock"),
    STOCK_INSUFFICIENT_RESERVED(HttpStatus.CONFLICT, "Not enough reserved stock"),
    STOCK_SAME_LOCATION(HttpStatus.BAD_REQUEST, "Source and destination locations cannot be same"),
    STOCK_CONCURRENT_CONFLICT(HttpStatus.CONFLICT, "Concurrent stock operation failed. Please retry"),
    STOCK_INCONSISTENT_STATE(HttpStatus.INTERNAL_SERVER_ERROR, "Inconsistent stock state"),

    TASK_NOT_FOUND(HttpStatus.NOT_FOUND, "Task not found"),
    TASK_CANNOT_BE_MODIFIED(HttpStatus.BAD_REQUEST, "Task cannot be modified in current status"),
    TASK_LOCATION_REQUIRED(HttpStatus.BAD_REQUEST, "Required location is missing"),
    TASK_CANNOT_CHANGE_PRODUCT(HttpStatus.BAD_REQUEST, "Cannot change product for task linked to order"),
    TASK_CANNOT_CHANGE_ORDER(HttpStatus.BAD_REQUEST, "Cannot change order for existing task"),
    TASK_INVALID_QUANTITY(HttpStatus.BAD_REQUEST, "Invalid quantity"),
    TASK_NUMBER_GENERATION_FAILED(HttpStatus.CONFLICT, "Failed to generate unique task number"),
    TASK_UNSUPPORTED_TYPE(HttpStatus.BAD_REQUEST, "Unsupported task type for stock operation");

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
