package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.event.OrderItemCompletedEvent;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Order;
import ru.tsvetikov.warehouse.router.model.entity.OrderItem;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.repository.OrderItemRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderItemRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.OrderItemResponse;
import ru.tsvetikov.warehouse.router.model.enums.OrderStatus;
import ru.tsvetikov.warehouse.router.model.enums.OrderType;
import ru.tsvetikov.warehouse.router.model.mapper.OrderItemMapper;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;


@Slf4j
@Service
@RequiredArgsConstructor
public class OrderItemService {
    private final OrderItemRepository orderItemRepository;
    private final OrderItemMapper orderItemMapper;
    private final StockService stockService;
    private final ProductService productService;
    private final ApplicationEventPublisher eventPublisher;
    private final OrderQueryService orderQueryService;


    @Transactional
    public OrderItemResponse create(String orderNumber, OrderItemRequest request) {
        Order order = findOrderByNumberOrThrow(orderNumber);
        return create(order, request);
    }

    @Transactional
    public OrderItemResponse create(Order order, OrderItemRequest request) {
        validateOrderCanBeModified(order);

        Product product = findProductBySkuOrThrow(request.productSku());
        checkProductNotInOrder(order, product);

        if (order.getType() == OrderType.OUTBOUND) {
            stockService.checkAvailability(request.productSku(), request.quantity());
        }

        OrderItem item = orderItemMapper.toEntity(request);
        item.setOrder(order);
        item.setProduct(product);

        OrderItem saved = orderItemRepository.save(item);
        return orderItemMapper.toResponseDto(saved);
    }

    @Transactional(readOnly = true)
    public OrderItemResponse getById(String orderNumber, Long id) {
        OrderItem item = findOrderItemOrThrow(id);
        validateOrderItemBelongsToOrder(item, orderNumber);
        return orderItemMapper.toResponseDto(item);
    }

    @Transactional(readOnly = true)
    public Page<OrderItemResponse> getByOrder(String orderNumber, Pageable pageable) {
        Order order = findOrderByNumberOrThrow(orderNumber);
        return orderItemRepository.findByOrderId(order.getId(), pageable)
                .map(orderItemMapper::toResponseDto);
    }

    @Transactional
    public OrderItemResponse replace(String orderNumber, Long id, OrderItemRequest request) {
        OrderItem item = findOrderItemOrThrow(id);
        Order order = findOrderByNumberOrThrow(orderNumber);

        validateOrderItemBelongsToOrder(item, orderNumber);
        validateOrderCanBeModified(item.getOrder());

        boolean productChanged = request.productSku() != null && !request.productSku().equals(item.getProduct().getSku());
        boolean quantityChanged = request.quantity() != null && !request.quantity().equals(item.getQuantity());

        if (productChanged) {
            Product newProduct = findProductBySkuOrThrow(request.productSku());
            checkProductNotInOrder(item.getOrder(), newProduct);
            item.setProduct(newProduct);
        }

        if (quantityChanged) {
            if (request.quantity() <= 0) {
                throw new BusinessException(ORDER_ITEM_INVALID_QUANTITY, "Quantity must be positive");
            }
            item.setQuantity(request.quantity());
        }

        if (order.getType() == OrderType.OUTBOUND && (productChanged || quantityChanged)) {
            stockService.checkAvailability(item.getProduct().getSku(), item.getQuantity());
        }

        orderItemMapper.updateEntityFromPut(request, item);
        OrderItem updated = orderItemRepository.save(item);
        return orderItemMapper.toResponseDto(updated);
    }

    @Transactional
    public void delete(String orderNumber, Long id) {
        OrderItem item = findOrderItemOrThrow(id);
        validateOrderItemBelongsToOrder(item, orderNumber);
        validateOrderCanBeModified(item.getOrder());
        orderItemRepository.delete(item);
    }

    @Transactional
    public void addCollectedQuantity(Order order, Product product, int quantityToAdd) {
        OrderItem orderItem = orderItemRepository.findByOrderAndProduct(order, product)
                .orElseThrow(() -> new BusinessException(ORDER_ITEM_NOT_FOUND,
                        String.format("OrderItem not found for order %s and product %s", order.getOrderNumber(), product.getSku())));

        int newCollected = orderItem.getCollectedQuantity() + quantityToAdd;
        setCollectedQuantity(order.getOrderNumber(), orderItem.getId(), newCollected);
    }

    @Transactional(readOnly = true)
    public int getRemainingQuantity(Order order, Product product) {
        OrderItem orderItem = orderItemRepository.findByOrderAndProduct(order, product)
                .orElseThrow(() -> new BusinessException(ORDER_ITEM_NOT_FOUND));
        return orderItem.getQuantity() - orderItem.getCollectedQuantity();
    }

    @Transactional
    public OrderItemResponse setCollectedQuantity(String orderNumber, Long id, Integer collectedQuantity) {
        OrderItem item = findOrderItemOrThrow(id);
        validateOrderItemBelongsToOrder(item, orderNumber);

        if (collectedQuantity == null) {
            throw new BusinessException(ORDER_ITEM_INVALID_QUANTITY, "Collected quantity must not be null");
        }
        if (collectedQuantity < 0) {
            throw new BusinessException(ORDER_ITEM_INVALID_QUANTITY, "Collected quantity cannot be negative");
        }
        if (collectedQuantity > item.getQuantity()) {
            throw new BusinessException(ORDER_ITEM_QUANTITY_EXCEEDS, "Collected quantity cannot exceed ordered quantity");
        }

        item.setCollectedQuantity(collectedQuantity);
        OrderItem updated = orderItemRepository.save(item);

        if (updated.isFullyCollected()) {
            eventPublisher.publishEvent(new OrderItemCompletedEvent(updated));
            log.info("Order item {} fully collected. Event published.", id);
        }

        log.info("Updated collected quantity for item {}: {}/{}", id, collectedQuantity, item.getQuantity());
        return orderItemMapper.toResponseDto(updated);
    }

    private OrderItem findOrderItemOrThrow(Long id) {
        return orderItemRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ORDER_ITEM_NOT_FOUND,
                        String.format("Order item with id %d not found", id)));
    }

    private Order findOrderByNumberOrThrow(String orderNumber) {
        return orderQueryService.getOrderEntityByNumber(orderNumber);
    }

    private Product findProductBySkuOrThrow(String sku) {
        return productService.getBySku(sku);
    }

    private void validateOrderCanBeModified(Order order) {
        if (order.getStatus() != OrderStatus.NEW) {
            throw new BusinessException(ORDER_CANNOT_BE_MODIFIED,
                    String.format("Cannot modify order with status: %s", order.getStatus()));
        }
    }

    private void checkProductNotInOrder(Order order, Product product) {
        if (orderItemRepository.existsByOrderIdAndProductId(order.getId(), product.getId())) {
            throw new BusinessException(ORDER_ITEM_DUPLICATE);
        }
    }

    private void validateOrderItemBelongsToOrder(OrderItem orderItem, String expectedOrderNumber) {
        String actualOrderNumber = orderItem.getOrder().getOrderNumber();
        if (!expectedOrderNumber.equals(actualOrderNumber)) {
            throw new BusinessException(ORDER_ITEM_WRONG_ORDER,
                    String.format("Order item %d belongs to order '%s', not '%s'", orderItem.getId(), actualOrderNumber, expectedOrderNumber));
        }
    }
}