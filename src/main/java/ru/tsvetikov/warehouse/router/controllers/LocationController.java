package ru.tsvetikov.warehouse.router.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ru.tsvetikov.warehouse.router.model.dto.request.LocationPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.LocationRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.LocationResponse;
import ru.tsvetikov.warehouse.router.model.enums.LocationType;
import ru.tsvetikov.warehouse.router.service.LocationService;
import ru.tsvetikov.warehouse.router.utils.PageRequestFactory;
import ru.tsvetikov.warehouse.router.web.SortingFields;

@Tag(name = "Locations", description = "Управление ячейками склада")
@RestController
@RequestMapping("/api/locations")
@RequiredArgsConstructor
public class LocationController {

    private final LocationService locationService;

    @Operation(summary = "Создать локацию")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public LocationResponse create(@RequestBody @Valid LocationRequest request) {
        return locationService.create(request);
    }

    @Operation(summary = "Получить локацию по ID")
    @GetMapping("/{id}")
    public LocationResponse getById(@PathVariable Long id) {
        return locationService.getById(id);
    }

    @Operation(summary = "Получить все локации с пагинацией, фильтром по типу и поиском")
    @GetMapping
    public Page<LocationResponse> getAll(
            @RequestParam(defaultValue = "1") @Min(1) Integer page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) Integer perPage,
            @RequestParam(defaultValue = "code") String sort,
            @RequestParam(defaultValue = "ASC") Sort.Direction order,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) LocationType type
    ) {
        Pageable pageable = PageRequestFactory.create(
                page, perPage, sort, order,
                SortingFields.LOCATION, SortingFields.LOCATION_DEFAULT);

        return locationService.getAll(type, search, pageable);
    }

    @Operation(summary = "Полная замена локации")
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public LocationResponse replace(@PathVariable Long id, @Valid @RequestBody LocationRequest request) {
        return locationService.replace(id, request);
    }

    @Operation(summary = "Частичное обновление локации")
    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public LocationResponse patch(@PathVariable Long id, @Valid @RequestBody LocationPatchRequest request) {
        return locationService.patch(id, request);
    }

    @Operation(summary = "Удалить локацию")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public void delete(@PathVariable Long id) {
        locationService.delete(id);
    }

    @Operation(summary = "Восстановить локацию")
    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public LocationResponse activate(@PathVariable Long id) {
        return locationService.activate(id);
    }
}