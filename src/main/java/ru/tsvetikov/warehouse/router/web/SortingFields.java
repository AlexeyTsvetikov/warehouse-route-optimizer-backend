package ru.tsvetikov.warehouse.router.web;

import java.util.Set;

public final class SortingFields {
    private SortingFields() {
    }

    public static final Set<String> CATEGORY = Set.of("id", "name", "createdAt");
    public static final String CATEGORY_DEFAULT = "name";

    public static final Set<String> LOCATION = Set.of("id", "code", "type", "createdAt");
    public static final String LOCATION_DEFAULT = "code";

    public static final Set<String> PRODUCT = Set.of("id", "name", "sku", "createdAt");
    public static final String PRODUCT_DEFAULT = "sku";

    public static final Set<String> USER = Set.of("id", "username", "firstName", "lastName", "role", "createdAt");
    public static final String USER_DEFAULT = "username";

    public static final Set<String> ORDER = Set.of("id", "orderNumber", "status", "type", "createdAt", "completedAt");
    public static final String ORDER_DEFAULT = "orderNumber";

    public static final Set<String> ORDER_ITEM = Set.of("id", "quantity", "collectedQuantity", "createdAt");
    public static final String ORDER_ITEM_DEFAULT = "id";

    public static final Set<String> STOCK = Set.of(
            "id",
            "product.sku",
            "product.name",
            "location.code",
            "quantity",
            "reservedQuantity",
            "inboundDate",
            "updatedAt"
    );
    public static final String STOCK_DEFAULT = "id";

    public static final Set<String> TASK = Set.of("id", "taskNumber", "status", "type", "createdAt");

    public static final String TASK_DEFAULT = "id";
}
