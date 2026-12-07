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
import ru.tsvetikov.warehouse.router.model.dto.request.ProductPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.ProductRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.ProductResponse;
import ru.tsvetikov.warehouse.router.service.ProductService;
import ru.tsvetikov.warehouse.router.utils.PageRequestFactory;
import ru.tsvetikov.warehouse.router.web.SortingFields;

@Tag(name = "Products", description = "Управление товарами на складе")
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;

    @Operation(summary = "Создать новый товар")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ProductResponse create(@RequestBody @Valid ProductRequest request) {
        return productService.create(request);
    }

    @Operation(summary = "Получить товар по ID")
    @GetMapping("/{id}")
    public ProductResponse getById(@PathVariable Long id) {
        return productService.getById(id);
    }

    @Operation(summary = "Получить все товары с пагинацией, фильтром по категории и поиском")
    @GetMapping
    public Page<ProductResponse> getAll(
            @RequestParam(required = false) Long category,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "1") @Min(1) Integer page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) Integer perPage,
            @RequestParam(defaultValue = "sku") String sort,
            @RequestParam(defaultValue = "ASC") Sort.Direction order
    ) {
        Pageable pageable = PageRequestFactory.create(
                page, perPage, sort, order,
                SortingFields.PRODUCT, SortingFields.PRODUCT_DEFAULT);

        return productService.getAll(category, search, pageable);
    }

    @Operation(summary = "Полная замена товара")
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ProductResponse replace(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.replace(id, request);
    }

    @Operation(summary = "Частичное обновление товара")
    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ProductResponse patch(@PathVariable Long id, @Valid @RequestBody ProductPatchRequest request) {
        return productService.patch(id, request);
    }

    @Operation(summary = "Удалить товар")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public void delete(@PathVariable Long id) {
        productService.delete(id);
    }

    @Operation(summary = "Восстановить товар")
    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ProductResponse activate(@PathVariable Long id) {
        return productService.activate(id);
    }
}