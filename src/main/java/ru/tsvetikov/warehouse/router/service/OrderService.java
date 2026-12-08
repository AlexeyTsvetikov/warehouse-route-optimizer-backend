package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.event.OrderProcessingStartedEvent;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Order;
import ru.tsvetikov.warehouse.router.model.entity.OrderItem;
import ru.tsvetikov.warehouse.router.model.repository.OrderRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderItemRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderWithItemsRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.OrderResponse;
import ru.tsvetikov.warehouse.router.model.enums.OrderStatus;
import ru.tsvetikov.warehouse.router.model.enums.OrderType;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.model.mapper.OrderMapper;

import java.time.Instant;
import java.util.List;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    private final OrderItemService orderItemService;
    private final StockService stockService;
    private final ApplicationEventPublisher eventPublisher;
    private final WarehouseTaskService warehouseTaskService;


    @Transactional
    public OrderResponse createEmptyOrder(OrderRequest request) {
        Order order = orderMapper.toEntity(request);
        order.setOrderNumber(generateUniqueOrderNumber());
        return saveOrThrowDuplicate(order);
    }


    @Transactional
    public OrderResponse createOrderWithItems(OrderWithItemsRequest request) {
        Order order = orderMapper.toEntity(request.order());
        order.setOrderNumber(generateUniqueOrderNumber());
        Order savedOrder = saveOrThrowDuplicateEntity(order);

        if (request.items() != null && !request.items().isEmpty()) {
            addItemsToOrder(savedOrder, request.items());
        }

        log.info("Created order {} with {} items", savedOrder.getOrderNumber(),
                request.items() != null ? request.items().size() : 0);
        return orderMapper.toResponseDto(savedOrder);
    }

    @Transactional(readOnly = true)
    public OrderResponse getByNumber(String orderNumber) {
        return orderMapper.toResponseDto(findOrderByNumberOrThrow(orderNumber));
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> getAll(String query, List<OrderStatus> statuses, Pageable pageable) {
        boolean hasQuery = query != null && !query.isBlank();
        boolean hasStatuses = statuses != null && !statuses.isEmpty();

        Page<Order> page;
        if (hasQuery && hasStatuses) {
            page = orderRepository.searchByStatusesAndQuery(statuses, query.trim(), pageable);
        } else if (hasStatuses) {
            page = orderRepository.findByStatusIn(statuses, pageable);
        } else if (hasQuery) {
            page = orderRepository.search(query.trim(), pageable);
        } else {
            page = orderRepository.findAll(pageable);
        }
        return page.map(orderMapper::toResponseDto);
    }

    @Transactional
    public OrderResponse replace(String orderNumber, OrderRequest request) {
        Order order = findOrderByNumberOrThrow(orderNumber);
        validateOrderCanBeUpdated(order);

        orderMapper.updateEntityFromPut(request, order);
        Order updated = orderRepository.save(order);

        log.info("Replaced order: {}", orderNumber);
        return orderMapper.toResponseDto(updated);
    }

    @Transactional
    public void delete(String orderNumber) {
        Order order = findOrderByNumberOrThrow(orderNumber);
        validateOrderCanBeDeleted(order);

        orderRepository.delete(order);
        log.info("Deleted order: {}", orderNumber);
    }

    @Transactional
    public OrderResponse startProcessing(String orderNumber) {
        Order order = findOrderByNumberOrThrow(orderNumber);

        if (order.getStatus() != OrderStatus.NEW) {
            throw new BusinessException(ORDER_WRONG_STATUS, "Can only start processing NEW orders");
        }
        if (order.getOrderItems().isEmpty()) {
            throw new BusinessException(ORDER_EMPTY);
        }

        order.setStatus(OrderStatus.PROCESSING);
        Order updated = orderRepository.save(order);

        eventPublisher.publishEvent(new OrderProcessingStartedEvent(orderNumber));
        log.info("Started processing order: {}", orderNumber);
        return orderMapper.toResponseDto(updated);
    }

    @Transactional
    public OrderResponse completeInboundOrder(String orderNumber) {
        Order order = findOrderByNumberOrThrow(orderNumber);

        if (order.getStatus() != OrderStatus.PROCESSING) {
            throw new BusinessException(ORDER_WRONG_STATUS, "Can only complete PROCESSING orders");
        }
        if (order.getType() != OrderType.INBOUND) {
            throw new BusinessException(ORDER_NOT_INBOUND);
        }

        logShortages(order);

        warehouseTaskService.cancelTasksForOrder(orderNumber);

        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(Instant.now());
        Order updated = orderRepository.save(order);

        log.info("Completed inbound order (possibly partial): {}", orderNumber);
        return orderMapper.toResponseDto(updated);
    }

    @Transactional
    public OrderResponse completeOutboundOrder(String orderNumber) {
        Order order = findOrderByNumberOrThrow(orderNumber);

        if (order.getStatus() != OrderStatus.PROCESSING) {
            throw new BusinessException(ORDER_WRONG_STATUS, "Can only complete PROCESSING orders");
        }

        WarehouseTaskType requiredTaskType = getRequiredTaskType(order);
        if (!warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, requiredTaskType)) {
            throw new BusinessException(ORDER_TASKS_NOT_COMPLETED,
                    String.format("Cannot complete order: not all %s tasks are completed", requiredTaskType));
        }

        logShortages(order);

        releaseRemainingStock(order);

        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(Instant.now());
        Order updated = orderRepository.save(order);

        log.info("Completed order: {}", orderNumber);
        return orderMapper.toResponseDto(updated);
    }

    @Transactional
    public OrderResponse cancelOrder(String orderNumber) {
        Order order = findOrderByNumberOrThrow(orderNumber);

        if (order.getStatus() == OrderStatus.COMPLETED) {
            throw new BusinessException(ORDER_WRONG_STATUS, "Cannot cancel COMPLETED order");
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessException(ORDER_ALREADY_CANCELLED);
        }

        if (order.getStatus() == OrderStatus.PROCESSING) {
            warehouseTaskService.cancelTasksForOrder(orderNumber);
        }

        order.setStatus(OrderStatus.CANCELLED);
        Order updated = orderRepository.save(order);

        log.info("Cancelled order: {}", orderNumber);
        return orderMapper.toResponseDto(updated);
    }

    private Order findOrderByNumberOrThrow(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new BusinessException(ORDER_NOT_FOUND,
                        String.format("Order with number '%s' not found", orderNumber)));
    }

    private OrderResponse saveOrThrowDuplicate(Order order) {
        return orderMapper.toResponseDto(saveOrThrowDuplicateEntity(order));
    }

    private Order saveOrThrowDuplicateEntity(Order order) {
        try {
            return orderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ORDER_NUMBER_GENERATION_FAILED);
        }
    }

    private void logShortages(Order order) {
        for (OrderItem item : order.getOrderItems()) {
            if (!item.isFullyCollected()) {
                log.warn("Order {} item {} has shortage: ordered {}, collected {}",
                        order.getOrderNumber(), item.getProduct().getSku(),
                        item.getQuantity(), item.getCollectedQuantity());
            }
        }
    }

    private void validateOrderCanBeUpdated(Order order) {
        if (order.getStatus() != OrderStatus.NEW) {
            throw new BusinessException(ORDER_CANNOT_BE_UPDATED,
                    String.format("Cannot replace order with status: %s", order.getStatus()));
        }
    }

    private void validateOrderCanBeDeleted(Order order) {
        if (order.getStatus() != OrderStatus.NEW) {
            throw new BusinessException(ORDER_CANNOT_BE_DELETED,
                    String.format("Cannot delete order with status: %s", order.getStatus()));
        }
    }

    private void addItemsToOrder(Order order, List<OrderItemRequest> itemRequests) {
        for (OrderItemRequest itemRequest : itemRequests) {
            orderItemService.create(order, itemRequest);
        }
    }

    private WarehouseTaskType getRequiredTaskType(Order order) {
        return order.getType() == OrderType.INBOUND ? WarehouseTaskType.RECEIVING : WarehouseTaskType.PICKING;
    }

    private String generateUniqueOrderNumber() {
        long maxId = orderRepository.findMaxId().orElse(0L);
        int attempts = 0;
        while (attempts < 3) {
            String candidate = String.format("ORD-%05d", maxId + 1 + attempts);
            if (!orderRepository.existsByOrderNumber(candidate)) {
                return candidate;
            }
            attempts++;
        }
        throw new BusinessException(ORDER_NUMBER_GENERATION_FAILED);
    }

    private void releaseRemainingStock(Order order) {
        for (OrderItem item : order.getOrderItems()) {
            int reservedQuantity = item.getQuantity() - item.getCollectedQuantity();
            if (reservedQuantity > 0) {
                stockService.releaseReserved(item.getProduct().getSku(), reservedQuantity);
            }
        }
    }
}