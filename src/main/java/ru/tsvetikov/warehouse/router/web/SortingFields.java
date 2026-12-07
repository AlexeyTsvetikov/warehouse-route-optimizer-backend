package ru.tsvetikov.warehouse.router.web;

import java.util.Set;

public final class SortingFields {
    private SortingFields() {}

    public static final Set<String> CATEGORY = Set.of("id", "name", "createdAt");
    public static final String CATEGORY_DEFAULT = "name";

    public static final Set<String> LOCATION = Set.of("id", "code", "type", "createdAt");
    public static final String LOCATION_DEFAULT = "code";

    public static final Set<String> PRODUCT = Set.of("id", "name", "sku", "createdAt");
    public static final String PRODUCT_DEFAULT = "sku";
}
