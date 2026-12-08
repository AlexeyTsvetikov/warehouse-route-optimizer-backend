package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.*;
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
import ru.tsvetikov.warehouse.router.testdata.OrderItemTestData;
import ru.tsvetikov.warehouse.router.testdata.OrderTestData;
import ru.tsvetikov.warehouse.router.testdata.ProductTestData;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;


@ExtendWith(MockitoExtension.class)
class OrderItemServiceTest {

    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private OrderItemMapper orderItemMapper;
    @Mock
    private ProductService productService;
    @Mock
    private StockService stockService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private OrderQueryService orderQueryService;

    @InjectMocks
    private OrderItemService orderItemService;

    @Nested
    class Create {

        @Test
        void shouldCreateItemByOrderNumberForInboundOrder() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request();
            Order order = OrderTestData.entityBuilder().id(1L).type(OrderType.INBOUND).status(OrderStatus.NEW).build();
            Product product = ProductTestData.entityBuilder().id(1L).build();
            OrderItem item = OrderItemTestData.entityBuilder().order(null).product(null).build();
            OrderItemResponse response = OrderItemTestData.response();

            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(orderItemRepository.existsByOrderIdAndProductId(1L, 1L)).thenReturn(false);
            when(orderItemMapper.toEntity(request)).thenReturn(item);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.create(orderNumber, request);

            assertThat(result).isEqualTo(response);
            assertThat(item.getOrder()).isEqualTo(order);
            assertThat(item.getProduct()).isEqualTo(product);
            verifyNoInteractions(stockService);
        }

        @Test
        void shouldCheckStockAvailabilityWhenOrderIsOutbound() {
            OrderItemRequest request = OrderItemTestData.request();
            Order order = OrderTestData.entityBuilder().id(1L).type(OrderType.OUTBOUND).status(OrderStatus.NEW).build();
            Product product = ProductTestData.entityBuilder().id(1L).build();
            OrderItem item = OrderItemTestData.entityBuilder().order(null).product(null).build();
            OrderItemResponse response = OrderItemTestData.response();

            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(orderItemRepository.existsByOrderIdAndProductId(1L, 1L)).thenReturn(false);
            when(orderItemMapper.toEntity(request)).thenReturn(item);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.create(order, request);

            assertThat(result).isEqualTo(response);
            verify(stockService).checkAvailability("BRP-ENG-001", 10);
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "NEW", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenOrderStatusIsNotNew(OrderStatus invalidStatus) {
            OrderItemRequest request = OrderItemTestData.request();
            Order order = OrderTestData.entityBuilder().id(1L).status(invalidStatus).build();

            assertThatThrownBy(() -> orderItemService.create(order, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_CANNOT_BE_MODIFIED);

            verifyNoInteractions(productService, stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenProductAlreadyInOrder() {
            OrderItemRequest request = OrderItemTestData.request();
            Order order = OrderTestData.entityBuilder().id(1L).status(OrderStatus.NEW).build();
            Product product = ProductTestData.entityBuilder().id(1L).build();

            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(orderItemRepository.existsByOrderIdAndProductId(1L, 1L)).thenReturn(true);

            assertThatThrownBy(() -> orderItemService.create(order, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_DUPLICATE);

            verifyNoInteractions(stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenOrderNotFoundByNumber() {
            String orderNumber = "ORD-99999";
            OrderItemRequest request = OrderItemTestData.request();

            when(orderQueryService.getOrderEntityByNumber(orderNumber))
                    .thenThrow(new BusinessException(ORDER_NOT_FOUND));

            assertThatThrownBy(() -> orderItemService.create(orderNumber, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(productService, stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }
    }

    @Nested
    class GetById {

        @Test
        void shouldReturnOrderItem() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).build();
            OrderItemResponse response = OrderItemTestData.response();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            assertThat(orderItemService.getById(orderNumber, 1L)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(orderItemRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderItemService.getById("ORD-00001", 99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_NOT_FOUND);

            verifyNoInteractions(orderItemMapper);
        }

        @Test
        void shouldThrowWhenItemBelongsToDifferentOrder() {
            Order otherOrder = OrderTestData.entityBuilder().orderNumber("ORD-00002").build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(otherOrder).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.getById("ORD-00001", 1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_WRONG_ORDER);

            verifyNoInteractions(orderItemMapper);
        }
    }

    @Nested
    class GetByOrder {

        private final Pageable pageable = PageRequest.of(0, 10);

        @Test
        void shouldReturnPagedItemsForOrder() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).build();
            OrderItemResponse response = OrderItemTestData.response();
            Page<OrderItem> page = new PageImpl<>(List.of(item), pageable, 1);

            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(orderItemRepository.findByOrderId(1L, pageable)).thenReturn(page);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            Page<OrderItemResponse> result = orderItemService.getByOrder(orderNumber, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderItemRepository).findByOrderId(1L, pageable);
        }

        @Test
        void shouldThrowWhenOrderNotFound() {
            String orderNumber = "ORD-99999";
            when(orderQueryService.getOrderEntityByNumber(orderNumber))
                    .thenThrow(new BusinessException(ORDER_NOT_FOUND));

            assertThatThrownBy(() -> orderItemService.getByOrder(orderNumber, pageable))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(orderItemRepository, orderItemMapper);
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldReplaceProductAndQuantityForOutboundOrder() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request("BRP-ENG-002", 15);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber)
                    .type(OrderType.OUTBOUND).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();
            Product newProduct = ProductTestData.entityBuilder().id(2L).sku("BRP-ENG-002").build();
            OrderItemResponse response = OrderItemTestData.response(15, 10);

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(productService.getBySku("BRP-ENG-002")).thenReturn(newProduct);
            when(orderItemRepository.existsByOrderIdAndProductId(1L, 2L)).thenReturn(false);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.replace(orderNumber, 1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(item.getProduct()).isEqualTo(newProduct);
            assertThat(item.getQuantity()).isEqualTo(15);
            verify(stockService).checkAvailability("BRP-ENG-002", 15);
            verify(orderItemMapper).updateEntityFromPut(request, item);
        }

        @Test
        void shouldNotCheckStockOrFetchProductWhenUnchanged() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request("BRP-ENG-001", 10);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber)
                    .type(OrderType.OUTBOUND).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();
            OrderItemResponse response = OrderItemTestData.response();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.replace(orderNumber, 1L, request);

            assertThat(result).isEqualTo(response);
            verifyNoInteractions(productService, stockService);
            verify(orderItemMapper).updateEntityFromPut(request, item);
        }

        @Test
        void shouldNotCheckStockWhenOrderIsInboundEvenIfChanged() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request("BRP-ENG-001", 20);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber)
                    .type(OrderType.INBOUND).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();
            OrderItemResponse response = OrderItemTestData.response(20, 10);

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.replace(orderNumber, 1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(item.getQuantity()).isEqualTo(20);
            verifyNoInteractions(stockService);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @ValueSource(ints = {0, -1, -10})
        void shouldThrowWhenQuantityIsNotPositive(int invalidQuantity) {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request("BRP-ENG-001", invalidQuantity);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);

            assertThatThrownBy(() -> orderItemService.replace(orderNumber, 1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_INVALID_QUANTITY);

            verifyNoInteractions(stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNewProductAlreadyInOrder() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request("BRP-ENG-002", 10);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).build();
            Product newProduct = ProductTestData.entityBuilder().id(2L).sku("BRP-ENG-002").build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(productService.getBySku("BRP-ENG-002")).thenReturn(newProduct);
            when(orderItemRepository.existsByOrderIdAndProductId(1L, 2L)).thenReturn(true);

            assertThatThrownBy(() -> orderItemService.replace(orderNumber, 1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_DUPLICATE);

            verifyNoInteractions(stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenItemBelongsToDifferentOrder() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request();
            Order requestedOrder = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            Order actualOrder = OrderTestData.entityBuilder().orderNumber("ORD-00002").build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(actualOrder).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(requestedOrder);

            assertThatThrownBy(() -> orderItemService.replace(orderNumber, 1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_WRONG_ORDER);

            verifyNoInteractions(productService, stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "NEW", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenOrderStatusIsNotNew(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request();
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).status(invalidStatus).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);

            assertThatThrownBy(() -> orderItemService.replace(orderNumber, 1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_CANNOT_BE_MODIFIED);

            verifyNoInteractions(productService, stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenItemNotFound() {
            when(orderItemRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderItemService.replace("ORD-00001", 99L, OrderItemTestData.request()))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_NOT_FOUND);

            verifyNoInteractions(orderQueryService, productService, stockService, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldKeepExistingValuesWhenRequestFieldsAreNull() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request(null, null);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber)
                    .type(OrderType.OUTBOUND).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();
            OrderItemResponse response = OrderItemTestData.response();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.replace(orderNumber, 1L, request);

            assertThat(result).isEqualTo(response);
            verifyNoInteractions(productService, stockService);
            verify(orderItemMapper).updateEntityFromPut(request, item);
        }

        @Test
        void shouldCheckStockWhenOnlyQuantityChangedInOutboundOrder() {
            String orderNumber = "ORD-00001";
            OrderItemRequest request = OrderItemTestData.request("BRP-ENG-001", 25);
            Order order = OrderTestData.entityBuilder().id(1L).orderNumber(orderNumber)
                    .type(OrderType.OUTBOUND).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();
            OrderItemResponse response = OrderItemTestData.response(25, 10);

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderQueryService.getOrderEntityByNumber(orderNumber)).thenReturn(order);
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.replace(orderNumber, 1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(item.getQuantity()).isEqualTo(25);
            verifyNoInteractions(productService);
            verify(stockService).checkAvailability("BRP-ENG-001", 25);
        }

    }

    @Nested
    class Delete {

        @Test
        void shouldDeleteOrderItemWhenStatusIsNew() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).status(OrderStatus.NEW).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            orderItemService.delete(orderNumber, 1L);

            verify(orderItemRepository).delete(item);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(orderItemRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderItemService.delete("ORD-00001", 99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_NOT_FOUND);

            verify(orderItemRepository, never()).delete(any());
        }

        @Test
        void shouldThrowWhenItemBelongsToDifferentOrder() {
            Order otherOrder = OrderTestData.entityBuilder().orderNumber("ORD-00002").build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(otherOrder).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.delete("ORD-00001", 1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_WRONG_ORDER);

            verify(orderItemRepository, never()).delete(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "NEW", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenOrderStatusIsNotNew(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).status(invalidStatus).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.delete(orderNumber, 1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_CANNOT_BE_MODIFIED);

            verify(orderItemRepository, never()).delete(any());
        }
    }

    @Nested
    class SetCollectedQuantity {

        @Test
        void shouldUpdateCollectedQuantityWithoutEventWhenNotFullyCollected() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).collectedQuantity(0).build();
            OrderItemResponse response = OrderItemTestData.response(10, 7);

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.setCollectedQuantity(orderNumber, 1L, 7);

            assertThat(result).isEqualTo(response);
            assertThat(item.getCollectedQuantity()).isEqualTo(7);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void shouldPublishEventWhenFullyCollected() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).collectedQuantity(5).build();
            OrderItemResponse response = OrderItemTestData.response(10, 10);

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(response);

            OrderItemResponse result = orderItemService.setCollectedQuantity(orderNumber, 1L, 10);

            assertThat(result).isEqualTo(response);
            assertThat(item.getCollectedQuantity()).isEqualTo(10);
            verify(eventPublisher).publishEvent(new OrderItemCompletedEvent(item));
        }

        @Test
        void shouldThrowWhenCollectedQuantityIsNull() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.setCollectedQuantity(orderNumber, 1L, null))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_INVALID_QUANTITY);

            verifyNoInteractions(eventPublisher, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenCollectedQuantityIsNegative() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.setCollectedQuantity(orderNumber, 1L, -1))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_INVALID_QUANTITY);

            verifyNoInteractions(eventPublisher, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenCollectedQuantityExceedsOrdered() {
            String orderNumber = "ORD-00001";
            Order order = OrderTestData.entityBuilder().orderNumber(orderNumber).build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(order).quantity(10).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.setCollectedQuantity(orderNumber, 1L, 11))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_QUANTITY_EXCEEDS);

            verifyNoInteractions(eventPublisher, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(orderItemRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderItemService.setCollectedQuantity("ORD-00001", 99L, 5))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_NOT_FOUND);

            verifyNoInteractions(eventPublisher, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenItemBelongsToDifferentOrder() {
            Order otherOrder = OrderTestData.entityBuilder().orderNumber("ORD-00002").build();
            OrderItem item = OrderItemTestData.entityBuilder().id(1L).order(otherOrder).build();

            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));

            assertThatThrownBy(() -> orderItemService.setCollectedQuantity("ORD-00001", 1L, 5))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_WRONG_ORDER);

            verifyNoInteractions(eventPublisher, orderItemMapper);
            verify(orderItemRepository, never()).save(any());
        }
    }

    @Nested
    class AddCollectedQuantity {

        @Test
        void shouldAddQuantityToExistingCollectedAmount() {
            Order order = OrderTestData.entityBuilder().orderNumber("ORD-00001").build();
            Product product = ProductTestData.entityBuilder().build();
            OrderItem item = OrderItemTestData.entityBuilder()
                    .id(1L)
                    .order(order)
                    .product(product)
                    .quantity(10)
                    .collectedQuantity(4)
                    .build();

            when(orderItemRepository.findByOrderAndProduct(order, product)).thenReturn(Optional.of(item));
            when(orderItemRepository.findById(1L)).thenReturn(Optional.of(item));
            when(orderItemRepository.save(item)).thenReturn(item);
            when(orderItemMapper.toResponseDto(item)).thenReturn(OrderItemTestData.response(10, 10));

            orderItemService.addCollectedQuantity(order, product, 6);

            assertThat(item.getCollectedQuantity()).isEqualTo(10);
            verify(eventPublisher).publishEvent(new OrderItemCompletedEvent(item));
        }

        @Test
        void shouldThrowWhenOrderItemNotFoundForOrderAndProduct() {
            Order order = OrderTestData.entityBuilder().orderNumber("ORD-00001").build();
            Product product = ProductTestData.entityBuilder().build();

            when(orderItemRepository.findByOrderAndProduct(order, product)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderItemService.addCollectedQuantity(order, product, 5))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_NOT_FOUND);

            verify(orderItemRepository, never()).save(any());
            verifyNoInteractions(eventPublisher, orderItemMapper);
        }
    }

    @Nested
    class GetRemainingQuantity {

        @Test
        void shouldReturnRemainingQuantity() {
            Order order = OrderTestData.entityBuilder().build();
            Product product = ProductTestData.entityBuilder().build();
            OrderItem item = OrderItemTestData.entityBuilder()
                    .order(order)
                    .product(product)
                    .quantity(10)
                    .collectedQuantity(4)
                    .build();

            when(orderItemRepository.findByOrderAndProduct(order, product)).thenReturn(Optional.of(item));

            int remaining = orderItemService.getRemainingQuantity(order, product);

            assertThat(remaining).isEqualTo(6);
        }

        @Test
        void shouldThrowWhenOrderItemNotFound() {
            Order order = OrderTestData.entityBuilder().build();
            Product product = ProductTestData.entityBuilder().build();

            when(orderItemRepository.findByOrderAndProduct(order, product)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderItemService.getRemainingQuantity(order, product))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ITEM_NOT_FOUND);
        }
    }

}