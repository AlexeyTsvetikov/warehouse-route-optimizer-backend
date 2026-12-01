package ru.tsvetikov.warehouse.router.web;

import java.util.Set;

public final class SortingFields {
    private SortingFields() {}
    public static final Set<String> CATEGORY = Set.of("id", "name", "createdAt");
    public static final String CATEGORY_DEFAULT = "name";
}
