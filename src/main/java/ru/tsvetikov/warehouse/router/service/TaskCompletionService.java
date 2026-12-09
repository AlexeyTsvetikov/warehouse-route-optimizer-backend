package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.event.TaskCompletedEvent;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.WarehouseTask;
import ru.tsvetikov.warehouse.router.model.repository.WarehouseTaskRepository;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.TASK_NOT_FOUND;


@Slf4j
@Service
@RequiredArgsConstructor
public class TaskCompletionService {

    private final WarehouseTaskRepository warehouseTaskRepository;
    private final OrderItemService orderItemService;
    private final StockService stockService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void finalizeTask(Long taskId, Integer confirmedQuantity) {
        WarehouseTask task = warehouseTaskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(TASK_NOT_FOUND,
                        String.format("Task with id %d not found", taskId)));

        stockService.applyTaskResult(task, confirmedQuantity);

        if (task.getOrder() != null && task.getProduct() != null) {
            orderItemService.addCollectedQuantity(
                    task.getOrder(),
                    task.getProduct(),
                    confirmedQuantity
            );
        }

        eventPublisher.publishEvent(new TaskCompletedEvent(task));

        log.info("Task {} finalized - OrderItem updated with quantity {}", taskId, confirmedQuantity);
    }
}
