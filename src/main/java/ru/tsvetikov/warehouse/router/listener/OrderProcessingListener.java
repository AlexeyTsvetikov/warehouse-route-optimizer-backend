package ru.tsvetikov.warehouse.router.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import ru.tsvetikov.warehouse.router.event.OrderItemCompletedEvent;
import ru.tsvetikov.warehouse.router.event.OrderProcessingStartedEvent;
import ru.tsvetikov.warehouse.router.exception.AppException;
import ru.tsvetikov.warehouse.router.model.entity.Order;
import ru.tsvetikov.warehouse.router.model.entity.OrderItem;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;
import ru.tsvetikov.warehouse.router.model.repository.OrderRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.WarehouseTaskRequest;
import ru.tsvetikov.warehouse.router.model.enums.OrderType;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.service.OrderService;
import ru.tsvetikov.warehouse.router.service.StockService;
import ru.tsvetikov.warehouse.router.service.WarehouseTaskManager;

import java.util.Comparator;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderProcessingListener {

    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final WarehouseTaskManager warehouseTaskManager;
    private final StockService  stockService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onOrderProcessingStarted(OrderProcessingStartedEvent event) {
        String orderNumber = event.orderNumber();
        Order order = orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new AppException(
                        String.format("Order with number '%s' not found", orderNumber), HttpStatus.NOT_FOUND));

        WarehouseTaskType taskType = order.getType() == OrderType.INBOUND
                ? WarehouseTaskType.RECEIVING
                : WarehouseTaskType.PICKING;

        for (OrderItem orderItem : order.getOrderItems()) {
            Product product = orderItem.getProduct();

            if (taskType == WarehouseTaskType.PICKING) {
                List<Stock> stocks = stockService.findAvailableStocksByProductSku(product.getSku());

                if (stocks.isEmpty()) {
                    log.warn("No stock found for product {}", product.getSku());
                    continue;
                }

                stocks.sort(Comparator.comparingDouble(s ->
                        Math.abs(s.getLocation().getCoordX()) +
                        Math.abs(s.getLocation().getCoordY())));

                int remaining = orderItem.getQuantity();
                for (Stock stock : stocks) {
                    if (remaining <= 0) break;

                    int available = stock.getQuantity() - stock.getReservedQuantity();
                    int toPick = Math.min(available, remaining);

                    if (toPick > 0) {
                        WarehouseTaskRequest request = WarehouseTaskRequest.builder()
                                .type(WarehouseTaskType.PICKING)
                                .productSku(product.getSku())
                                .plannedQuantity(toPick)
                                .sourceLocationCode(stock.getLocation().getCode())
                                .orderNumber(orderNumber)
                                .build();
                        warehouseTaskManager.createSingleTask(request);
                        remaining -= toPick;
                    }
                }

                if (remaining > 0) {
                    log.warn("Could not fulfill full quantity {} for product {}. Shortage: {}",
                            orderItem.getQuantity(), product.getSku(), remaining);
                }
            } else {
                String targetLocationCode = warehouseTaskManager.findNearestReceivingLocation(0.0, 0.0);
                WarehouseTaskRequest request = WarehouseTaskRequest.builder()
                        .type(taskType)
                        .productSku(product.getSku())
                        .plannedQuantity(orderItem.getQuantity())
                        .targetLocationCode(targetLocationCode)
                        .orderNumber(orderNumber)
                        .build();
                warehouseTaskManager.createSingleTask(request);
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onOrderItemCompleted(OrderItemCompletedEvent event) {
        OrderItem orderItem = event.orderItem();
        Order order = orderItem.getOrder();

        boolean allCompleted = order.getOrderItems().stream()
                .allMatch(OrderItem::isFullyCollected);

        if (allCompleted) {
            try {
                if (order.getType() == OrderType.INBOUND) {
                    orderService.completeInboundOrder(order.getOrderNumber());
                } else {
                    orderService.completeOutboundOrder(order.getOrderNumber());
                }
                log.info("Order {} fully completed automatically!", order.getOrderNumber());
            } catch (Exception e) {
                log.warn("Order {} not ready yet: {}", order.getOrderNumber(), e.getMessage());
            }
        }
    }
}
