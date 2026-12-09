package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import ru.tsvetikov.warehouse.router.event.TaskCompletedEvent;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Order;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.WarehouseTask;
import ru.tsvetikov.warehouse.router.model.repository.WarehouseTaskRepository;
import ru.tsvetikov.warehouse.router.testdata.OrderTestData;
import ru.tsvetikov.warehouse.router.testdata.ProductTestData;
import ru.tsvetikov.warehouse.router.testdata.WarehouseTaskTestData;

import java.util.Optional;

import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.TASK_NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class TaskCompletionServiceTest {

    @Mock
    private WarehouseTaskRepository warehouseTaskRepository;

    @Mock
    private OrderItemService orderItemService;

    @Mock
    private StockService stockService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private TaskCompletionService taskCompletionService;

    @Test
    void shouldFinalizeTaskAndUpdateOrderItemWhenOrderAndProductPresent() {
        Order order = OrderTestData.entityBuilder().build();
        Product product = ProductTestData.entityBuilder().build();
        WarehouseTask task = WarehouseTaskTestData.entityBuilder()
                .id(1L)
                .order(order)
                .product(product)
                .build();

        when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(task));

        taskCompletionService.finalizeTask(1L, 10);

        verify(stockService).applyTaskResult(task, 10);
        verify(orderItemService).addCollectedQuantity(order, product, 10);
        verify(eventPublisher).publishEvent(new TaskCompletedEvent(task));
    }

    @Test
    void shouldSkipOrderItemUpdateWhenOrderIsNull() {
        Product product = ProductTestData.entityBuilder().build();
        WarehouseTask task = WarehouseTaskTestData.entityBuilder()
                .id(1L)
                .order(null)
                .product(product)
                .build();

        when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(task));

        taskCompletionService.finalizeTask(1L, 10);

        verify(stockService).applyTaskResult(task, 10);
        verifyNoInteractions(orderItemService);
        verify(eventPublisher).publishEvent(new TaskCompletedEvent(task));
    }

    @Test
    void shouldSkipOrderItemUpdateWhenProductIsNull() {
        Order order = OrderTestData.entityBuilder().build();
        WarehouseTask task = WarehouseTaskTestData.entityBuilder()
                .id(1L)
                .order(order)
                .product(null)
                .build();

        when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(task));

        taskCompletionService.finalizeTask(1L, 10);

        verify(stockService).applyTaskResult(task, 10);
        verifyNoInteractions(orderItemService);
        verify(eventPublisher).publishEvent(new TaskCompletedEvent(task));
    }

    @Test
    void shouldThrowWhenTaskNotFound() {
        when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskCompletionService.finalizeTask(99L, 10))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(TASK_NOT_FOUND);

        verifyNoInteractions(stockService, orderItemService, eventPublisher);
    }
}
