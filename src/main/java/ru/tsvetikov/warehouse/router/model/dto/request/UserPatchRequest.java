package ru.tsvetikov.warehouse.router.model.dto.request;

import jakarta.validation.constraints.Size;
import ru.tsvetikov.warehouse.router.model.enums.Role;

public record UserPatchRequest(
        @Size(min = 3, max = 50) String username,
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        Role role
) {}
