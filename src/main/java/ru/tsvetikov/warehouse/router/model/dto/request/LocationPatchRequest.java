package ru.tsvetikov.warehouse.router.model.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import ru.tsvetikov.warehouse.router.model.enums.LocationType;

public record LocationPatchRequest(
        @Size(max = 100) String code,
        LocationType type,
        @Positive Double width,
        @Positive Double height,
        @Positive Double depth,
        @Positive Double maxWeight,
        @Min(0) Double coordX,
        @Min(0) Double coordY,
        @Size(max = 500) String description
) {}
