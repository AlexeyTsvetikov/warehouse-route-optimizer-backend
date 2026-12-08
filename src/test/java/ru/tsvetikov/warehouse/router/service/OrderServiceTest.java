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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import ru.tsvetikov.warehouse.router.event.OrderProcessingStartedEvent;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Order;
import ru.tsvetikov.warehouse.router.model.entity.OrderItem;
import ru.tsvetikov.warehouse.router.model.repository.OrderRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.OrderWithItemsRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.OrderResponse;
import ru.tsvetikov.warehouse.router.model.enums.OrderStatus;
import ru.tsvetikov.warehouse.router.model.enums.OrderType;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.model.mapper.OrderMapper;
import ru.tsvetikov.warehouse.router.testdata.OrderItemTestData;
import ru.tsvetikov.warehouse.router.testdata.OrderTestData;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderMapper orderMapper;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private OrderItemService orderItemService;

    @Mock
    private StockService stockService;

    @Mock
    private WarehouseTaskService warehouseTaskService;

    @InjectMocks
    private OrderService orderService;

    @Nested
    class CreateEmptyOrder {

        @Test
        void shouldCreateOrderWhenDatabaseIsEmpty() {
            OrderRequest request = OrderTestData.request();
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();
            OrderResponse response = OrderTestData.response();

            when(orderMapper.toEntity(request)).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.empty());
            when(orderRepository.existsByOrderNumber("ORD-00001")).thenReturn(false);
            when(orderRepository.saveAndFlush(order)).thenReturn(order);
            when(orderMapper.toResponseDto(order)).thenReturn(response);

            OrderResponse result = orderService.createEmptyOrder(request);

            assertThat(result).isEqualTo(response);
            assertThat(order.getOrderNumber()).isEqualTo("ORD-00001");
        }

        @Test
        void shouldRetryOrderNumberGenerationWhenCandidateExists() {
            OrderRequest request = OrderTestData.request();
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();
            OrderResponse response = OrderTestData.response();

            when(orderMapper.toEntity(request)).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.of(5L));
            when(orderRepository.existsByOrderNumber("ORD-00006")).thenReturn(true);
            when(orderRepository.existsByOrderNumber("ORD-00007")).thenReturn(false);
            when(orderRepository.saveAndFlush(order)).thenReturn(order);
            when(orderMapper.toResponseDto(order)).thenReturn(response);

            OrderResponse result = orderService.createEmptyOrder(request);

            assertThat(result).isEqualTo(response);
            assertThat(order.getOrderNumber()).isEqualTo("ORD-00007");
        }

        @Test
        void shouldThrowWhenOrderNumberGenerationExhaustsAttempts() {
            OrderRequest request = OrderTestData.request();
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();

            when(orderMapper.toEntity(request)).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.of(10L));
            when(orderRepository.existsByOrderNumber(anyString())).thenReturn(true);

            assertThatThrownBy(() -> orderService.createEmptyOrder(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NUMBER_GENERATION_FAILED);

            verify(orderRepository, times(3)).existsByOrderNumber(anyString());
            verify(orderRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowGenerationFailedOnRaceCondition() {
            OrderRequest request = OrderTestData.request();
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();

            when(orderMapper.toEntity(request)).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(orderRepository.existsByOrderNumber("ORD-00001")).thenReturn(false);
            when(orderRepository.saveAndFlush(order)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> orderService.createEmptyOrder(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NUMBER_GENERATION_FAILED);
        }
    }

    @Nested
    class CreateOrderWithItems {

        @Test
        void shouldCreateOrderWithItems() {
            OrderWithItemsRequest request = OrderTestData.requestWithItems();
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();
            OrderResponse response = OrderTestData.response();

            when(orderMapper.toEntity(request.order())).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(orderRepository.existsByOrderNumber("ORD-00001")).thenReturn(false);
            when(orderRepository.saveAndFlush(order)).thenReturn(order);
            when(orderMapper.toResponseDto(order)).thenReturn(response);

            OrderResponse result = orderService.createOrderWithItems(request);

            assertThat(result).isEqualTo(response);
            assertThat(order.getOrderNumber()).isEqualTo("ORD-00001");
            verify(orderItemService).create(order, request.items().getFirst());
        }

        @Test
        void shouldCreateOrderWhenItemsListIsEmpty() {
            OrderWithItemsRequest request = OrderTestData.requestWithItems(List.of());
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();
            OrderResponse response = OrderTestData.response();

            when(orderMapper.toEntity(request.order())).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(orderRepository.existsByOrderNumber("ORD-00001")).thenReturn(false);
            when(orderRepository.saveAndFlush(order)).thenReturn(order);
            when(orderMapper.toResponseDto(order)).thenReturn(response);

            OrderResponse result = orderService.createOrderWithItems(request);

            assertThat(result).isEqualTo(response);
            verifyNoInteractions(orderItemService);
        }

        @Test
        void shouldCreateOrderWhenItemsIsNull() {
            OrderWithItemsRequest request = OrderTestData.requestWithoutItems();
            Order order = OrderTestData.entityBuilder().orderNumber(null).build();
            OrderResponse response = OrderTestData.response();

            when(orderMapper.toEntity(request.order())).thenReturn(order);
            when(orderRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(orderRepository.existsByOrderNumber("ORD-00001")).thenReturn(false);
            when(orderRepository.saveAndFlush(order)).thenReturn(order);
            when(orderMapper.toResponseDto(order)).thenReturn(response);

            OrderResponse result = orderService.createOrderWithItems(request);

            assertThat(result).isEqualTo(response);
            verifyNoInteractions(orderItemService);
        }
    }

    @Nested
    class GetByNumber {

        @Test
        void shouldReturnOrder() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().build();
            OrderResponse response = OrderTestData.response();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(orderService.getByNumber(orderNumber)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.getByNumber(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(orderMapper);
        }
    }

    @Nested
    class GetAll {

        private final Pageable pageable = PageRequest.of(0, 10);
        private final Order entity = OrderTestData.entityBuilder().id(1L).build();
        private final OrderResponse response = OrderTestData.response();
        private final Page<Order> page = new PageImpl<>(List.of(entity), pageable, 1);

        @Test
        void shouldReturnAllWhenNoFilters() {
            when(orderRepository.findAll(pageable)).thenReturn(page);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            Page<OrderResponse> result = orderService.getAll(null, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderRepository).findAll(pageable);
        }

        @Test
        void shouldReturnAllWhenStatusesListIsEmpty() {
            when(orderRepository.findAll(pageable)).thenReturn(page);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            Page<OrderResponse> result = orderService.getAll(null, List.of(), pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderRepository).findAll(pageable);
            verify(orderRepository, never()).findByStatusIn(anyList(), any());
        }

        @Test
        void shouldSearchWhenOnlyQueryProvided() {
            when(orderRepository.search("ORD", pageable)).thenReturn(page);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            Page<OrderResponse> result = orderService.getAll("  ORD  ", null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderRepository).search("ORD", pageable);
        }

        @Test
        void shouldFilterByStatusesWhenOnlyStatusesProvided() {
            List<OrderStatus> statuses = List.of(OrderStatus.NEW);
            when(orderRepository.findByStatusIn(statuses, pageable)).thenReturn(page);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            Page<OrderResponse> result = orderService.getAll(null, statuses, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderRepository).findByStatusIn(statuses, pageable);
        }

        @Test
        void shouldSearchWithinStatusesWhenBothProvided() {
            List<OrderStatus> statuses = List.of(OrderStatus.NEW);
            when(orderRepository.searchByStatusesAndQuery(statuses, "ORD", pageable)).thenReturn(page);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            Page<OrderResponse> result = orderService.getAll("  ORD  ", statuses, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderRepository).searchByStatusesAndQuery(statuses, "ORD", pageable);
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldFilterByStatusesWhenQueryIsBlank(String query) {
            List<OrderStatus> statuses = List.of(OrderStatus.NEW);
            when(orderRepository.findByStatusIn(statuses, pageable)).thenReturn(page);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            Page<OrderResponse> result = orderService.getAll(query, statuses, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(orderRepository).findByStatusIn(statuses, pageable);
            verify(orderRepository, never()).searchByStatusesAndQuery(anyList(), anyString(), any());
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldReplaceOrderWhenStatusIsNew() {
            String orderNumber = "ORD-00001";
            OrderRequest request = OrderTestData.request();
            Order entity = OrderTestData.entityBuilder().status(OrderStatus.NEW).build();
            OrderResponse response = OrderTestData.response();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.replace(orderNumber, request);

            assertThat(result).isEqualTo(response);
            verify(orderMapper).updateEntityFromPut(request, entity);
            verify(orderRepository).save(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            OrderRequest request = OrderTestData.request();
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.replace(orderNumber, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "NEW", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotNew(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            OrderRequest request = OrderTestData.request();
            Order entity = OrderTestData.entityBuilder().status(invalidStatus).build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.replace(orderNumber, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_CANNOT_BE_UPDATED);

            verifyNoInteractions(orderMapper);
            verify(orderRepository, never()).save(any());
        }
    }

    @Nested
    class Delete {

        @Test
        void shouldDeleteOrderWhenStatusIsNew() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().status(OrderStatus.NEW).build();
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            orderService.delete(orderNumber);

            verify(orderRepository).delete(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.delete(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verify(orderRepository, never()).delete(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "NEW", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotNew(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().status(invalidStatus).build();
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.delete(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_CANNOT_BE_DELETED);

            verify(orderRepository, never()).delete(any());
        }
    }

    @Nested
    class StartProcessing {

        @Test
        void shouldStartProcessingWhenNewAndHasItems() {
            String orderNumber = "ORD-00001";
            OrderItem item = OrderItemTestData.entityBuilder().build();
            Order entity = OrderTestData.entityBuilder()
                    .status(OrderStatus.NEW)
                    .orderItems(List.of(item))
                    .build();
            OrderResponse response = OrderTestData.response(OrderStatus.PROCESSING);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.startProcessing(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.PROCESSING);
            verify(eventPublisher).publishEvent(new OrderProcessingStartedEvent(orderNumber));
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.startProcessing(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(eventPublisher, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "NEW", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotNew(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder()
                    .status(invalidStatus)
                    .orderItems(List.of(OrderItemTestData.entityBuilder().build()))
                    .build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.startProcessing(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_WRONG_STATUS);

            verifyNoInteractions(eventPublisher, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenOrderHasNoItems() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder()
                    .status(OrderStatus.NEW)
                    .orderItems(List.of())
                    .build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.startProcessing(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_EMPTY);

            verifyNoInteractions(eventPublisher, orderMapper);
            verify(orderRepository, never()).save(any());
        }
    }

    @Nested
    class CompleteInboundOrder {

        @Test
        void shouldCompleteInboundOrderWhenAllItemsCollected() {
            String orderNumber = "ORD-00001";
            OrderItem item = OrderItemTestData.entityBuilder()
                    .quantity(10)
                    .collectedQuantity(10)
                    .build();
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.INBOUND)
                    .status(OrderStatus.PROCESSING)
                    .orderItems(List.of(item))
                    .completedAt(null)
                    .build();
            OrderResponse response = OrderTestData.response(OrderStatus.COMPLETED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.completeInboundOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.COMPLETED);
            assertThat(entity.getCompletedAt()).isNotNull();
            verify(warehouseTaskService).cancelTasksForOrder(orderNumber);
        }

        @Test
        void shouldCompleteInboundOrderWithShortages() {
            String orderNumber = "ORD-00001";
            OrderItem item = OrderItemTestData.entityBuilder()
                    .quantity(10)
                    .collectedQuantity(7)
                    .build();
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.INBOUND)
                    .status(OrderStatus.PROCESSING)
                    .orderItems(List.of(item))
                    .completedAt(null)
                    .build();
            OrderResponse response = OrderTestData.response(OrderStatus.COMPLETED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.completeInboundOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.COMPLETED);
            assertThat(entity.getCompletedAt()).isNotNull();
            verify(warehouseTaskService).cancelTasksForOrder(orderNumber);
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.completeInboundOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(warehouseTaskService, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "PROCESSING", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotProcessing(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.INBOUND)
                    .status(invalidStatus)
                    .build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.completeInboundOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_WRONG_STATUS);

            verifyNoInteractions(warehouseTaskService, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenOrderIsNotInbound() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.OUTBOUND)
                    .status(OrderStatus.PROCESSING)
                    .build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.completeInboundOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_INBOUND);

            verifyNoInteractions(warehouseTaskService, orderMapper);
            verify(orderRepository, never()).save(any());
        }
    }

    @Nested
    class CompleteOutboundOrder {

        @Test
        void shouldCompleteOutboundOrderWhenAllItemsCollected() {
            String orderNumber = "ORD-00001";
            OrderItem item = OrderItemTestData.entityBuilder()
                    .quantity(10)
                    .collectedQuantity(10)
                    .build();
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.OUTBOUND)
                    .status(OrderStatus.PROCESSING)
                    .orderItems(List.of(item))
                    .completedAt(null)
                    .build();
            OrderResponse response = OrderTestData.response(OrderStatus.COMPLETED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.PICKING))
                    .thenReturn(true);
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.completeOutboundOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.COMPLETED);
            assertThat(entity.getCompletedAt()).isNotNull();
            verifyNoInteractions(stockService);
        }

        @Test
        void shouldReleaseRemainingStockWhenOrderCompletedWithShortage() {
            String orderNumber = "ORD-00001";
            OrderItem item = OrderItemTestData.entityBuilder()
                    .quantity(10)
                    .collectedQuantity(7)
                    .build();
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.OUTBOUND)
                    .status(OrderStatus.PROCESSING)
                    .orderItems(List.of(item))
                    .completedAt(null)
                    .build();
            OrderResponse response = OrderTestData.response(OrderStatus.COMPLETED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.PICKING))
                    .thenReturn(true);
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.completeOutboundOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.COMPLETED);
            assertThat(entity.getCompletedAt()).isNotNull();
            verify(stockService).releaseReserved("BRP-ENG-001", 3);
        }

        @Test
        void shouldCheckReceivingTasksWhenOrderTypeIsInbound() {
            String orderNumber = "ORD-00001";
            OrderItem item = OrderItemTestData.entityBuilder().build();
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.INBOUND)
                    .status(OrderStatus.PROCESSING)
                    .orderItems(List.of(item))
                    .build();
            OrderResponse response = OrderTestData.response(OrderStatus.COMPLETED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.RECEIVING))
                    .thenReturn(true);
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.completeOutboundOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            verify(warehouseTaskService).areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.RECEIVING);
        }

        @Test
        void shouldThrowWhenNotAllTasksCompleted() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.OUTBOUND)
                    .status(OrderStatus.PROCESSING)
                    .build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.PICKING))
                    .thenReturn(false);

            assertThatThrownBy(() -> orderService.completeOutboundOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_TASKS_NOT_COMPLETED);

            verifyNoInteractions(stockService, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.completeOutboundOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(warehouseTaskService, stockService, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = OrderStatus.class, names = "PROCESSING", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotProcessing(OrderStatus invalidStatus) {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder()
                    .type(OrderType.OUTBOUND)
                    .status(invalidStatus)
                    .build();

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.completeOutboundOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_WRONG_STATUS);

            verifyNoInteractions(warehouseTaskService, stockService, orderMapper);
            verify(orderRepository, never()).save(any());
        }
    }

    @Nested
    class CancelOrder {

        @Test
        void shouldCancelNewOrderWithoutCancellingTasks() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().status(OrderStatus.NEW).build();
            OrderResponse response = OrderTestData.response(OrderStatus.CANCELLED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.cancelOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.CANCELLED);
            verifyNoInteractions(warehouseTaskService);
        }

        @Test
        void shouldCancelProcessingOrderAndCancelTasks() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().status(OrderStatus.PROCESSING).build();
            OrderResponse response = OrderTestData.response(OrderStatus.CANCELLED);

            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));
            when(orderRepository.save(entity)).thenReturn(entity);
            when(orderMapper.toResponseDto(entity)).thenReturn(response);

            OrderResponse result = orderService.cancelOrder(orderNumber);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(OrderStatus.CANCELLED);
            verify(warehouseTaskService).cancelTasksForOrder(orderNumber);
        }

        @Test
        void shouldThrowWhenOrderIsCompleted() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().status(OrderStatus.COMPLETED).build();
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.cancelOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_WRONG_STATUS);

            verifyNoInteractions(warehouseTaskService, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenOrderIsAlreadyCancelled() {
            String orderNumber = "ORD-00001";
            Order entity = OrderTestData.entityBuilder().status(OrderStatus.CANCELLED).build();
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> orderService.cancelOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_ALREADY_CANCELLED);

            verifyNoInteractions(warehouseTaskService, orderMapper);
            verify(orderRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            String orderNumber = "ORD-99999";
            when(orderRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> orderService.cancelOrder(orderNumber))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(ORDER_NOT_FOUND);

            verifyNoInteractions(warehouseTaskService, orderMapper);
            verify(orderRepository, never()).save(any());
        }
    }

}