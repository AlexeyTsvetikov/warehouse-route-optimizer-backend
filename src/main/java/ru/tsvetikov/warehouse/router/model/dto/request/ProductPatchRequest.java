package ru.tsvetikov.warehouse.router.model.dto.request;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ProductPatchRequest(
        @Size(max = 100) String sku,
        @Size(max = 255) String name,
        @Size(max = 1000) String description,
        @Positive Double weight,
        @Positive Double width,
        @Positive Double height,
        @Positive Double depth,
        @Size(max = 100) String categoryName
) {
}

