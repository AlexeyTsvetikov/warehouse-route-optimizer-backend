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
import ru.tsvetikov.warehouse.router.model.dto.request.OrderRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderWithItemsRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.OrderResponse;
import ru.tsvetikov.warehouse.router.model.enums.OrderStatus;
import ru.tsvetikov.warehouse.router.service.OrderService;
import ru.tsvetikov.warehouse.router.utils.PageRequestFactory;
import ru.tsvetikov.warehouse.router.web.SortingFields;

import java.util.List;

@Tag(name = "Orders", description = "Управление заказами")
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

    @Operation(summary = "Создать пустой заказ")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public OrderResponse createEmpty(@RequestBody @Valid OrderRequest request) {
        return orderService.createEmptyOrder(request);
    }

    @Operation(summary = "Создать заказ с товарами")
    @PostMapping("/with-items")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public OrderResponse createWithItems(@RequestBody @Valid OrderWithItemsRequest request) {
        return orderService.createOrderWithItems(request);
    }

    @Operation(summary = "Получить заказы с пагинацией, фильтром по статусам и поиском")
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'OPERATOR')")
    public Page<OrderResponse> getAll(
            @RequestParam(required = false) List<OrderStatus> statuses,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "1") @Min(1) Integer page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) Integer perPage,
            @RequestParam(defaultValue = "orderNumber") String sort,
            @RequestParam(defaultValue = "ASC") Sort.Direction order
    ) {
        Pageable pageable = PageRequestFactory.create(
                page, perPage, sort, order,
                SortingFields.ORDER, SortingFields.ORDER_DEFAULT);

        return orderService.getAll(search, statuses, pageable);
    }

    @Operation(summary = "Получить заказ по номеру")
    @GetMapping("/{orderNumber}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'OPERATOR')")
    public OrderResponse getByNumber(@PathVariable String orderNumber) {
        return orderService.getByNumber(orderNumber);
    }

    @Operation(summary = "Обновить заказ")
    @PutMapping("/{orderNumber}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public OrderResponse replace(@PathVariable String orderNumber, @RequestBody @Valid OrderRequest request) {
        return orderService.replace(orderNumber, request);
    }

    @Operation(summary = "Удалить заказ")
    @DeleteMapping("/{orderNumber}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public void delete(@PathVariable String orderNumber) {
        orderService.delete(orderNumber);
    }

    @Operation(summary = "Начать обработку заказа")
    @PostMapping("/{orderNumber}/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'OPERATOR')")
    public OrderResponse startProcessing(@PathVariable String orderNumber) {
        return orderService.startProcessing(orderNumber);
    }

    @Operation(summary = "Завершить заказ")
    @PostMapping("/{orderNumber}/complete")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'OPERATOR')")
    public OrderResponse completeOutboundOrder(@PathVariable String orderNumber) {
        return orderService.completeOutboundOrder(orderNumber);
    }

    @Operation(summary = "Завершить заказ приёмки")
    @PostMapping("/{orderNumber}/complete-inbound")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'OPERATOR')")
    public OrderResponse completeInboundOrder(@PathVariable String orderNumber) {
        return orderService.completeInboundOrder(orderNumber);
    }

    @Operation(summary = "Отменить заказ")
    @PostMapping("/{orderNumber}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'OPERATOR')")
    public OrderResponse cancel(@PathVariable String orderNumber) {
        return orderService.cancelOrder(orderNumber);
    }
}
