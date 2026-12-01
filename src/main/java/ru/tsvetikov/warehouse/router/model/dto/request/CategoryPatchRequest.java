package ru.tsvetikov.warehouse.router.model.dto.request;

import jakarta.validation.constraints.Size;

public record CategoryPatchRequest(
        @Size(max = 100, message = "Название не должно превышать 100 символов")
        String name,
        @Size(max = 500, message = "Описание не должно превышать 500 символов")
        String description
) {}
