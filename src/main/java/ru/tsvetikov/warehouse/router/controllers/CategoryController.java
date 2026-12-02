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
import ru.tsvetikov.warehouse.router.model.dto.request.CategoryPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.CategoryRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.CategoryResponse;
import ru.tsvetikov.warehouse.router.service.CategoryService;
import ru.tsvetikov.warehouse.router.utils.PageRequestFactory;
import ru.tsvetikov.warehouse.router.web.SortingFields;

@Tag(name = "Categories", description = "Управление категориями товаров")
@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
public class CategoryController {
    private final CategoryService categoryService;

    @Operation(summary = "Создать категорию")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(@RequestBody @Valid CategoryRequest request) {
        return categoryService.create(request);
    }

    @Operation(summary = "Получить категорию по ID")
    @GetMapping("/{id}")
    public CategoryResponse getCategory(@PathVariable Long id) {
        return categoryService.getById(id);
    }

    @Operation(summary = "Получить все категории с пагинацией и поиском")
    @GetMapping
    public Page<CategoryResponse> getAllCategories(
            @RequestParam(defaultValue = "1") @Min(1) Integer page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) Integer perPage,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "ASC") Sort.Direction order,
            @RequestParam(required = false) String search
    ) {
        Pageable pageable = PageRequestFactory.create(
                page, perPage, sort, order,
                SortingFields.CATEGORY, SortingFields.CATEGORY_DEFAULT);
        return categoryService.getAll(search, pageable);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Полная замена категории")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public CategoryResponse replace(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return categoryService.replace(id, request);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Частичное обновление категории")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public CategoryResponse patch(@PathVariable Long id, @Valid @RequestBody CategoryPatchRequest request) {
        return categoryService.patch(id, request);
    }

    @Operation(summary = "Удалить категорию")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCategory(@PathVariable Long id) {
        categoryService.delete(id);
    }

    @Operation(summary = "Восстановить категорию")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @PostMapping("/{id}/activate")
    public CategoryResponse activate(@PathVariable Long id) {
        return categoryService.activate(id);
    }
}

