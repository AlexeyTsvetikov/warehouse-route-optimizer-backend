package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.repository.WarehouseTaskRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.WarehouseTaskRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.WarehouseTaskResponse;
import ru.tsvetikov.warehouse.router.model.entity.*;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskStatus;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.model.mapper.WarehouseTaskMapper;
import ru.tsvetikov.warehouse.router.testdata.*;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;


@ExtendWith(MockitoExtension.class)
class WarehouseTaskServiceTest {

    @Mock
    private WarehouseTaskRepository warehouseTaskRepository;

    @Mock
    private WarehouseTaskMapper warehouseTaskMapper;

    @Mock
    private TaskCompletionService taskCompletionService;

    @Mock
    private StockService stockService;

    @Mock
    private ProductService productService;

    @Mock
    private LocationService locationService;

    @Mock
    private UserService userService;

    @Mock
    private OrderQueryService orderQueryService;

    @Mock
    private OrderItemService orderItemService;

    @InjectMocks
    private WarehouseTaskService warehouseTaskService;

    @Nested
    class Create {

        @Test
        void shouldCreatePickingTaskWithAssigneeOrderAndReserve() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.PICKING, "BRP-ENG-001", 10,
                    "PICK-01", null, "username", "ORD-00001", null, false);
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location source = LocationTestData.entityBuilder().code("PICK-01").build();
            User user = UserTestData.entityBuilder().username("username").build();
            Order order = OrderTestData.entityBuilder().orderNumber("ORD-00001").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("PICK-01")).thenReturn(source);
            when(warehouseTaskRepository.findMaxId()).thenReturn(Optional.empty());
            when(warehouseTaskRepository.existsByTaskNumber("TASK-00001")).thenReturn(false);
            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(orderQueryService.getOrderEntityByNumber("ORD-00001")).thenReturn(order);
            when(warehouseTaskRepository.saveAndFlush(any(WarehouseTask.class))).thenAnswer(inv -> inv.getArgument(0));
            when(warehouseTaskMapper.toResponseDto(any(WarehouseTask.class))).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.create(request);

            assertThat(result).isEqualTo(response);

            ArgumentCaptor<WarehouseTask> captor = ArgumentCaptor.forClass(WarehouseTask.class);
            verify(warehouseTaskRepository).saveAndFlush(captor.capture());
            WarehouseTask saved = captor.getValue();
            assertThat(saved.getTaskNumber()).isEqualTo("TASK-00001");
            assertThat(saved.getStatus()).isEqualTo(WarehouseTaskStatus.ASSIGNED);
            assertThat(saved.getAssignedUser()).isEqualTo(user);
            assertThat(saved.getOrder()).isEqualTo(order);
            assertThat(saved.getSourceLocation()).isEqualTo(source);
            assertThat(saved.getTargetLocation()).isNull();

            verify(stockService).reserveStockNearest("BRP-ENG-001", 10, 0.0, 0.0);
        }

        @Test
        void shouldCreateReceivingTaskWithoutAssigneeOrderAndReserve() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.RECEIVING, "BRP-ENG-001", 10,
                    null, "DSPS-01", null, null, 0, false);
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location target = LocationTestData.entityBuilder().code("DSPS-01").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("DSPS-01")).thenReturn(target);
            when(warehouseTaskRepository.findMaxId()).thenReturn(Optional.of(5L));
            when(warehouseTaskRepository.existsByTaskNumber("TASK-00006")).thenReturn(true);
            when(warehouseTaskRepository.existsByTaskNumber("TASK-00007")).thenReturn(false);
            when(warehouseTaskRepository.saveAndFlush(any(WarehouseTask.class))).thenAnswer(inv -> inv.getArgument(0));
            when(warehouseTaskMapper.toResponseDto(any(WarehouseTask.class))).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.create(request);

            assertThat(result).isEqualTo(response);

            ArgumentCaptor<WarehouseTask> captor = ArgumentCaptor.forClass(WarehouseTask.class);
            verify(warehouseTaskRepository).saveAndFlush(captor.capture());
            WarehouseTask saved = captor.getValue();
            assertThat(saved.getTaskNumber()).isEqualTo("TASK-00007");
            assertThat(saved.getStatus()).isEqualTo(WarehouseTaskStatus.CREATED);
            assertThat(saved.getAssignedUser()).isNull();
            assertThat(saved.getOrder()).isNull();

            verifyNoInteractions(userService, orderQueryService, stockService);
        }

        @Test
        void shouldSkipReserveWhenSkipReserveIsTrueOrTypeIsNotPicking() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.PICKING, "BRP-ENG-001", 10,
                    "PICK-01", null, null, "ORD-00001", null, true);
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location source = LocationTestData.entityBuilder().code("PICK-01").build();
            Order order = OrderTestData.entityBuilder().orderNumber("ORD-00001").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("PICK-01")).thenReturn(source);
            when(warehouseTaskRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(warehouseTaskRepository.existsByTaskNumber("TASK-00001")).thenReturn(false);
            when(orderQueryService.getOrderEntityByNumber("ORD-00001")).thenReturn(order);
            when(warehouseTaskRepository.saveAndFlush(any(WarehouseTask.class))).thenAnswer(inv -> inv.getArgument(0));
            when(warehouseTaskMapper.toResponseDto(any(WarehouseTask.class))).thenReturn(response);

            warehouseTaskService.create(request);

            verifyNoInteractions(stockService);
        }

        @Test
        void shouldNotReserveWhenOrderIsPresentAndTypeIsMovement() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.MOVEMENT, "BRP-ENG-001", 10,
                    "PICK-01", "DSPS-01", null, "ORD-00001", null, false);
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location source = LocationTestData.entityBuilder().code("PICK-01").build();
            Location target = LocationTestData.entityBuilder().code("DSPS-01").build();
            Order order = OrderTestData.entityBuilder().orderNumber("ORD-00001").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("PICK-01")).thenReturn(source);
            when(locationService.getByCode("DSPS-01")).thenReturn(target);
            when(warehouseTaskRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(warehouseTaskRepository.existsByTaskNumber("TASK-00001")).thenReturn(false);
            when(orderQueryService.getOrderEntityByNumber("ORD-00001")).thenReturn(order);
            when(warehouseTaskRepository.saveAndFlush(any(WarehouseTask.class))).thenAnswer(inv -> inv.getArgument(0));
            when(warehouseTaskMapper.toResponseDto(any(WarehouseTask.class))).thenReturn(response);

            warehouseTaskService.create(request);

            verifyNoInteractions(stockService);
        }

        @Test
        void shouldThrowWhenPickingHasNoSourceLocation() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.PICKING, "BRP-ENG-001", 10,
                    null, "DSPS-01", null, null, null, false);
            when(productService.getBySku("BRP-ENG-001")).thenReturn(ProductTestData.entityBuilder().build());
            when(locationService.getByCode("DSPS-01")).thenReturn(LocationTestData.entityBuilder().build());

            assertThatThrownBy(() -> warehouseTaskService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(warehouseTaskRepository);
        }

        @Test
        void shouldThrowWhenReceivingHasNoTargetLocation() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.RECEIVING, "BRP-ENG-001", 10,
                    "PICK-01", null, null, null, null, false);
            when(productService.getBySku("BRP-ENG-001")).thenReturn(ProductTestData.entityBuilder().build());
            when(locationService.getByCode("PICK-01")).thenReturn(LocationTestData.entityBuilder().build());

            assertThatThrownBy(() -> warehouseTaskService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(warehouseTaskRepository);
        }

        @Test
        void shouldThrowWhenMovementHasNoSourceLocation() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.MOVEMENT, "BRP-ENG-001", 10,
                    null, "DSPS-01", null, null, null, false);
            when(productService.getBySku("BRP-ENG-001")).thenReturn(ProductTestData.entityBuilder().build());
            when(locationService.getByCode("DSPS-01")).thenReturn(LocationTestData.entityBuilder().build());

            assertThatThrownBy(() -> warehouseTaskService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(warehouseTaskRepository);
        }

        @Test
        void shouldThrowWhenMovementHasNoTargetLocation() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.MOVEMENT, "BRP-ENG-001", 10,
                    "PICK-01", null, null, null, null, false);
            when(productService.getBySku("BRP-ENG-001")).thenReturn(ProductTestData.entityBuilder().build());
            when(locationService.getByCode("PICK-01")).thenReturn(LocationTestData.entityBuilder().build());

            assertThatThrownBy(() -> warehouseTaskService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(warehouseTaskRepository);
        }

        @Test
        void shouldThrowWhenTaskNumberGenerationExhaustsAttempts() {
            WarehouseTaskRequest request = WarehouseTaskTestData.request();
            when(productService.getBySku("BRP-ENG-001")).thenReturn(ProductTestData.entityBuilder().build());
            when(locationService.getByCode("PICK-01")).thenReturn(LocationTestData.entityBuilder().code("PICK-01").build());
            when(locationService.getByCode("DSPS-01")).thenReturn(LocationTestData.entityBuilder().code("DSPS-01").build());
            when(warehouseTaskRepository.findMaxId()).thenReturn(Optional.of(10L));
            when(warehouseTaskRepository.existsByTaskNumber(anyString())).thenReturn(true);
            assertThatThrownBy(() -> warehouseTaskService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NUMBER_GENERATION_FAILED);
            verify(warehouseTaskRepository, times(3)).existsByTaskNumber(anyString());
            verify(warehouseTaskRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowGenerationFailedOnRaceCondition() {
            WarehouseTaskRequest request = WarehouseTaskTestData.request();
            when(productService.getBySku("BRP-ENG-001")).thenReturn(ProductTestData.entityBuilder().build());
            when(locationService.getByCode("PICK-01")).thenReturn(LocationTestData.entityBuilder().code("PICK-01").build());
            when(locationService.getByCode("DSPS-01")).thenReturn(LocationTestData.entityBuilder().code("DSPS-01").build());
            when(warehouseTaskRepository.findMaxId()).thenReturn(Optional.of(0L));
            when(warehouseTaskRepository.existsByTaskNumber("TASK-00001")).thenReturn(false);
            when(userService.getUserEntityByUserName("username")).thenReturn(UserTestData.entityBuilder().build());
            when(orderQueryService.getOrderEntityByNumber("ORD-00001")).thenReturn(OrderTestData.entityBuilder().build());
            when(warehouseTaskRepository.saveAndFlush(any(WarehouseTask.class)))
                    .thenThrow(new DataIntegrityViolationException("unique"));
            assertThatThrownBy(() -> warehouseTaskService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NUMBER_GENERATION_FAILED);
        }
    }

    @Nested
    class GetById {

        @Test
        void shouldReturnTask() {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder().id(1L).build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(warehouseTaskService.getById(1L)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> warehouseTaskService.getById(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NOT_FOUND);

            verifyNoInteractions(warehouseTaskMapper);
        }
    }

    @Nested
    class GetAll {

        private final Pageable pageable = PageRequest.of(0, 10);
        private final WarehouseTask entity = WarehouseTaskTestData.entityBuilder().id(1L).build();
        private final WarehouseTaskResponse response = WarehouseTaskTestData.response();
        private final Page<WarehouseTask> page = new PageImpl<>(List.of(entity), pageable, 1);

        @Test
        void shouldReturnAllWhenNoFilters() {
            when(warehouseTaskRepository.findAll(pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getAll(null, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).findAll(pageable);
        }

        @Test
        void shouldSearchWhenOnlyQueryProvided() {
            when(warehouseTaskRepository.search("TASK", pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getAll("  TASK  ", null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).search("TASK", pageable);
        }

        @Test
        void shouldFilterByStatusWhenOnlyStatusProvided() {
            when(warehouseTaskRepository.findByStatus(WarehouseTaskStatus.CREATED, pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getAll(null, WarehouseTaskStatus.CREATED, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).findByStatus(WarehouseTaskStatus.CREATED, pageable);
        }

        @Test
        void shouldSearchWithinStatusWhenBothProvided() {
            when(warehouseTaskRepository.searchByStatus(WarehouseTaskStatus.CREATED, "TASK", pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getAll("  TASK  ", WarehouseTaskStatus.CREATED, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).searchByStatus(WarehouseTaskStatus.CREATED, "TASK", pageable);
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldFilterByStatusWhenQueryIsBlank(String query) {
            when(warehouseTaskRepository.findByStatus(WarehouseTaskStatus.CREATED, pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getAll(query, WarehouseTaskStatus.CREATED, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).findByStatus(WarehouseTaskStatus.CREATED, pageable);
            verify(warehouseTaskRepository, never()).searchByStatus(any(), anyString(), any());
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldReplaceTaskWithOrderAndAssignee() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.PICKING, "BRP-ENG-001", 8,
                    "PICK-01", null, "newUser", null, null, false);
            Order order = OrderTestData.entityBuilder().build();
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.CREATED)
                    .order(order)
                    .assignedUser(null)
                    .build();
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location source = LocationTestData.entityBuilder().code("PICK-01").build();
            User newUser = UserTestData.entityBuilder().username("newUser").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("PICK-01")).thenReturn(source);
            when(orderItemService.getRemainingQuantity(order, product)).thenReturn(10);
            when(userService.getUserEntityByUserName("newUser")).thenReturn(newUser);
            when(warehouseTaskRepository.save(entity)).thenReturn(entity);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(WarehouseTaskStatus.ASSIGNED);
            assertThat(entity.getAssignedUser()).isEqualTo(newUser);
            assertThat(entity.getPlannedQuantity()).isEqualTo(8);
            assertThat(entity.getTargetLocation()).isNull();
        }

        @Test
        void shouldReplaceTaskWithoutOrderAndAssignee() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.RECEIVING, "BRP-ENG-001", 15,
                    null, "DSPS-01", null, null, null, false);
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.CREATED)
                    .order(null)
                    .assignedUser(null)
                    .build();
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location target = LocationTestData.entityBuilder().code("DSPS-01").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("DSPS-01")).thenReturn(target);
            when(warehouseTaskRepository.save(entity)).thenReturn(entity);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(WarehouseTaskStatus.CREATED);
            verifyNoInteractions(orderItemService, userService);
        }

        @Test
        void shouldThrowWhenPlannedQuantityExceedsRemainingOrderQuantity() {
            WarehouseTaskRequest request = new WarehouseTaskRequest(
                    WarehouseTaskType.PICKING, "BRP-ENG-001", 15,
                    "PICK-01", null, null, null, null, false);
            Order order = OrderTestData.entityBuilder().build();
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.CREATED)
                    .order(order)
                    .build();
            Product product = ProductTestData.entityBuilder().sku("BRP-ENG-001").build();
            Location source = LocationTestData.entityBuilder().code("PICK-01").build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productService.getBySku("BRP-ENG-001")).thenReturn(product);
            when(locationService.getByCode("PICK-01")).thenReturn(source);
            when(orderItemService.getRemainingQuantity(order, product)).thenReturn(10);

            assertThatThrownBy(() -> warehouseTaskService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_INVALID_QUANTITY);

            verifyNoInteractions(userService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = WarehouseTaskStatus.class, names = "CREATED", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotCreated(WarehouseTaskStatus invalidStatus) {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder().id(1L).status(invalidStatus).build();
            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> warehouseTaskService.replace(1L, WarehouseTaskTestData.request()))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_CANNOT_BE_MODIFIED);

            verifyNoInteractions(productService, locationService, orderItemService, userService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> warehouseTaskService.replace(99L, WarehouseTaskTestData.request()))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NOT_FOUND);

            verifyNoInteractions(productService, locationService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class Delete {

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = WarehouseTaskStatus.class, names = {"CREATED", "ASSIGNED", "IN_PROGRESS"})
        void shouldCancelTaskWhenStatusIsAllowed(WarehouseTaskStatus allowedStatus) {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(allowedStatus)
                    .build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            warehouseTaskService.delete(1L);

            assertThat(entity.getStatus()).isEqualTo(WarehouseTaskStatus.CANCELLED);
            assertThat(entity.getUpdatedAt()).isNotNull();
            verify(stockService).applyTaskCancellation(entity);
            verify(warehouseTaskRepository).save(entity);
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = WarehouseTaskStatus.class, names = {"CREATED", "ASSIGNED", "IN_PROGRESS"}, mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotAllowed(WarehouseTaskStatus invalidStatus) {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(invalidStatus)
                    .build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> warehouseTaskService.delete(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_CANNOT_BE_MODIFIED);

            verifyNoInteractions(stockService);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> warehouseTaskService.delete(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NOT_FOUND);

            verifyNoInteractions(stockService);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class AssignTask {

        @Test
        void shouldAssignTaskWhenStatusIsCreated() {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.CREATED)
                    .assignedUser(null)
                    .build();
            User user = UserTestData.entityBuilder().username("username").build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(warehouseTaskRepository.save(entity)).thenReturn(entity);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.assignTask(1L, "username");

            assertThat(result).isEqualTo(response);
            assertThat(entity.getAssignedUser()).isEqualTo(user);
            assertThat(entity.getStatus()).isEqualTo(WarehouseTaskStatus.ASSIGNED);
            assertThat(entity.getUpdatedAt()).isNotNull();
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = WarehouseTaskStatus.class, names = "CREATED", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotCreated(WarehouseTaskStatus invalidStatus) {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(invalidStatus)
                    .build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> warehouseTaskService.assignTask(1L, "username"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_CANNOT_BE_MODIFIED);

            verifyNoInteractions(userService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> warehouseTaskService.assignTask(99L, "username"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NOT_FOUND);

            verifyNoInteractions(userService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class TakeAllTasks {

        private final Pageable expectedPageable = PageRequest.of(0, 500, Sort.by("createdAt"));

        @Test
        void shouldAssignAllCreatedTasksAndReturnCount() {
            WarehouseTask task1 = WarehouseTaskTestData.entityBuilder().id(1L).status(WarehouseTaskStatus.CREATED).build();
            WarehouseTask task2 = WarehouseTaskTestData.entityBuilder().id(2L).status(WarehouseTaskStatus.CREATED).build();
            WarehouseTaskResponse response1 = new WarehouseTaskResponse(1L, "TASK-00001", WarehouseTaskType.PICKING,
                    WarehouseTaskStatus.CREATED, null, "BRP-ENG-001", 10, 0, "PICK-01", "DSPS-01", "ORD-00001", null, null, null);
            WarehouseTaskResponse response2 = new WarehouseTaskResponse(2L, "TASK-00002", WarehouseTaskType.PICKING,
                    WarehouseTaskStatus.CREATED, null, "BRP-ENG-001", 10, 0, "PICK-01", "DSPS-01", "ORD-00001", null, null, null);
            User user = UserTestData.entityBuilder().username("username").build();

            when(warehouseTaskRepository.findByStatus(WarehouseTaskStatus.CREATED, expectedPageable))
                    .thenReturn(new PageImpl<>(List.of(task1, task2)));
            when(warehouseTaskMapper.toResponseDto(task1)).thenReturn(response1);
            when(warehouseTaskMapper.toResponseDto(task2)).thenReturn(response2);
            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(task1));
            when(warehouseTaskRepository.findById(2L)).thenReturn(Optional.of(task2));
            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(warehouseTaskRepository.save(any(WarehouseTask.class))).thenAnswer(inv -> inv.getArgument(0));

            int taken = warehouseTaskService.takeAllTasks("username");

            assertThat(taken).isEqualTo(2);
            assertThat(task1.getStatus()).isEqualTo(WarehouseTaskStatus.ASSIGNED);
            assertThat(task2.getStatus()).isEqualTo(WarehouseTaskStatus.ASSIGNED);
        }

        @Test
        void shouldSkipTasksThatFailWithBusinessException() {
            WarehouseTask task1 = WarehouseTaskTestData.entityBuilder().id(1L).status(WarehouseTaskStatus.CREATED).build();
            WarehouseTask task2 = WarehouseTaskTestData.entityBuilder().id(2L).status(WarehouseTaskStatus.CREATED).build();
            WarehouseTaskResponse response1 = new WarehouseTaskResponse(1L, "TASK-00001", WarehouseTaskType.PICKING,
                    WarehouseTaskStatus.CREATED, null, "BRP-ENG-001", 10, 0, "PICK-01", "DSPS-01", "ORD-00001", null, null, null);
            WarehouseTaskResponse response2 = new WarehouseTaskResponse(2L, "TASK-00002", WarehouseTaskType.PICKING,
                    WarehouseTaskStatus.CREATED, null, "BRP-ENG-001", 10, 0, "PICK-01", "DSPS-01", "ORD-00001", null, null, null);
            User user = UserTestData.entityBuilder().username("username").build();

            when(warehouseTaskRepository.findByStatus(WarehouseTaskStatus.CREATED, expectedPageable))
                    .thenReturn(new PageImpl<>(List.of(task1, task2)));
            when(warehouseTaskMapper.toResponseDto(task1)).thenReturn(response1);
            when(warehouseTaskMapper.toResponseDto(task2)).thenReturn(response2);
            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.empty());
            when(warehouseTaskRepository.findById(2L)).thenReturn(Optional.of(task2));
            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(warehouseTaskRepository.save(task2)).thenReturn(task2);

            int taken = warehouseTaskService.takeAllTasks("username");

            assertThat(taken).isEqualTo(1);
            assertThat(task2.getStatus()).isEqualTo(WarehouseTaskStatus.ASSIGNED);
        }

        @Test
        void shouldReturnZeroWhenNoCreatedTasksFound() {
            when(warehouseTaskRepository.findByStatus(WarehouseTaskStatus.CREATED, expectedPageable))
                    .thenReturn(Page.empty());

            int taken = warehouseTaskService.takeAllTasks("username");

            assertThat(taken).isZero();
            verifyNoInteractions(userService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class StartTask {

        @Test
        void shouldStartTaskWhenStatusIsAssigned() {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.ASSIGNED)
                    .build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(warehouseTaskRepository.save(entity)).thenReturn(entity);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.startTask(1L);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(WarehouseTaskStatus.IN_PROGRESS);
            assertThat(entity.getUpdatedAt()).isNotNull();
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = WarehouseTaskStatus.class, names = "ASSIGNED", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotAssigned(WarehouseTaskStatus invalidStatus) {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(invalidStatus)
                    .build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> warehouseTaskService.startTask(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_CANNOT_BE_MODIFIED);

            verifyNoInteractions(warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> warehouseTaskService.startTask(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NOT_FOUND);

            verifyNoInteractions(warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class CompleteTask {

        @Test
        void shouldCompleteTaskWithProvidedConfirmedQuantity() {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.IN_PROGRESS)
                    .plannedQuantity(10)
                    .confirmedQuantity(null)
                    .completedAt(null)
                    .build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(warehouseTaskRepository.save(entity)).thenReturn(entity);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.completeTask(1L, 8);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getStatus()).isEqualTo(WarehouseTaskStatus.COMPLETED);
            assertThat(entity.getConfirmedQuantity()).isEqualTo(8);
            assertThat(entity.getCompletedAt()).isNotNull();
            assertThat(entity.getUpdatedAt()).isNotNull();
            verify(taskCompletionService).finalizeTask(1L, 8);
        }

        @Test
        void shouldUsePlannedQuantityWhenConfirmedQuantityIsNull() {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.IN_PROGRESS)
                    .plannedQuantity(10)
                    .confirmedQuantity(null)
                    .build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(warehouseTaskRepository.save(entity)).thenReturn(entity);
            when(warehouseTaskMapper.toResponseDto(entity)).thenReturn(response);

            WarehouseTaskResponse result = warehouseTaskService.completeTask(1L, null);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getConfirmedQuantity()).isEqualTo(10);
            verify(taskCompletionService).finalizeTask(1L, 10);
        }

        @Test
        void shouldThrowWhenConfirmedQuantityIsNegative() {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(WarehouseTaskStatus.IN_PROGRESS)
                    .plannedQuantity(10)
                    .build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> warehouseTaskService.completeTask(1L, -1))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_INVALID_QUANTITY);

            verifyNoInteractions(taskCompletionService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] status = {0}")
        @EnumSource(value = WarehouseTaskStatus.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
        void shouldThrowWhenStatusIsNotInProgress(WarehouseTaskStatus invalidStatus) {
            WarehouseTask entity = WarehouseTaskTestData.entityBuilder()
                    .id(1L)
                    .status(invalidStatus)
                    .build();

            when(warehouseTaskRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> warehouseTaskService.completeTask(1L, 10))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_CANNOT_BE_MODIFIED);

            verifyNoInteractions(taskCompletionService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(warehouseTaskRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> warehouseTaskService.completeTask(99L, 10))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_NOT_FOUND);

            verifyNoInteractions(taskCompletionService, warehouseTaskMapper);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class CancelTasksForOrder {

        private final List<WarehouseTaskStatus> activeStatuses = List.of(
                WarehouseTaskStatus.CREATED,
                WarehouseTaskStatus.ASSIGNED,
                WarehouseTaskStatus.IN_PROGRESS
        );

        @Test
        void shouldCancelAllActiveTasksForOrder() {
            String orderNumber = "ORD-00001";
            WarehouseTask task1 = WarehouseTaskTestData.entityBuilder().id(1L).status(WarehouseTaskStatus.CREATED).build();
            WarehouseTask task2 = WarehouseTaskTestData.entityBuilder().id(2L).status(WarehouseTaskStatus.IN_PROGRESS).build();

            when(warehouseTaskRepository.findByOrderOrderNumberAndStatusIn(orderNumber, activeStatuses))
                    .thenReturn(List.of(task1, task2));

            warehouseTaskService.cancelTasksForOrder(orderNumber);

            assertThat(task1.getStatus()).isEqualTo(WarehouseTaskStatus.CANCELLED);
            assertThat(task1.getUpdatedAt()).isNotNull();
            assertThat(task2.getStatus()).isEqualTo(WarehouseTaskStatus.CANCELLED);
            assertThat(task2.getUpdatedAt()).isNotNull();

            verify(stockService).applyTaskCancellation(task1);
            verify(stockService).applyTaskCancellation(task2);
            verify(warehouseTaskRepository).save(task1);
            verify(warehouseTaskRepository).save(task2);
        }

        @Test
        void shouldDoNothingWhenNoActiveTasksFound() {
            String orderNumber = "ORD-00001";
            when(warehouseTaskRepository.findByOrderOrderNumberAndStatusIn(orderNumber, activeStatuses))
                    .thenReturn(List.of());

            warehouseTaskService.cancelTasksForOrder(orderNumber);

            verifyNoInteractions(stockService);
            verify(warehouseTaskRepository, never()).save(any());
        }
    }

    @Nested
    class AreAllTasksCompletedForOrder {

        @Test
        void shouldReturnTrueWhenAllNonCancelledTasksAreCompleted() {
            String orderNumber = "ORD-00001";
            WarehouseTask completedTask = WarehouseTaskTestData.entityBuilder().status(WarehouseTaskStatus.COMPLETED).build();
            WarehouseTask cancelledTask = WarehouseTaskTestData.entityBuilder().status(WarehouseTaskStatus.CANCELLED).build();

            when(warehouseTaskRepository.findByOrderNumberAndType(orderNumber, WarehouseTaskType.PICKING))
                    .thenReturn(List.of(completedTask, cancelledTask));

            boolean result = warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.PICKING);

            assertThat(result).isTrue();
        }

        @Test
        void shouldReturnFalseWhenAtLeastOneActiveTaskIsNotCompleted() {
            String orderNumber = "ORD-00001";
            WarehouseTask completedTask = WarehouseTaskTestData.entityBuilder().status(WarehouseTaskStatus.COMPLETED).build();
            WarehouseTask inProgressTask = WarehouseTaskTestData.entityBuilder().status(WarehouseTaskStatus.IN_PROGRESS).build();

            when(warehouseTaskRepository.findByOrderNumberAndType(orderNumber, WarehouseTaskType.PICKING))
                    .thenReturn(List.of(completedTask, inProgressTask));

            boolean result = warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.PICKING);

            assertThat(result).isFalse();
        }

        @Test
        void shouldReturnTrueWhenTaskListIsEmpty() {
            String orderNumber = "ORD-00001";
            when(warehouseTaskRepository.findByOrderNumberAndType(orderNumber, WarehouseTaskType.PICKING))
                    .thenReturn(List.of());

            boolean result = warehouseTaskService.areAllTasksCompletedForOrder(orderNumber, WarehouseTaskType.PICKING);

            assertThat(result).isTrue();
        }
    }

    @Nested
    class GetTasksByUserAndStatus {

        private final Pageable pageable = PageRequest.of(0, 10);
        private final List<WarehouseTaskStatus> defaultStatuses = List.of(
                WarehouseTaskStatus.CREATED,
                WarehouseTaskStatus.ASSIGNED,
                WarehouseTaskStatus.IN_PROGRESS,
                WarehouseTaskStatus.COMPLETED
        );

        @Test
        void shouldReturnTasksFilteredByProvidedStatuses() {
            User user = UserTestData.entityBuilder().id(1L).username("username").build();
            WarehouseTask task = WarehouseTaskTestData.entityBuilder().id(1L).build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();
            List<WarehouseTaskStatus> requestedStatuses = List.of(WarehouseTaskStatus.ASSIGNED, WarehouseTaskStatus.IN_PROGRESS);
            Page<WarehouseTask> page = new PageImpl<>(List.of(task), pageable, 1);

            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(warehouseTaskRepository.findByAssignedUserIdAndStatusIn(1L, requestedStatuses, pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(task)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getTasksByUserAndStatus("username", requestedStatuses, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).findByAssignedUserIdAndStatusIn(1L, requestedStatuses, pageable);
        }

        @Test
        void shouldUseDefaultStatusesWhenStatusesIsNull() {
            User user = UserTestData.entityBuilder().id(1L).username("username").build();
            WarehouseTask task = WarehouseTaskTestData.entityBuilder().id(1L).build();
            WarehouseTaskResponse response = WarehouseTaskTestData.response();
            Page<WarehouseTask> page = new PageImpl<>(List.of(task), pageable, 1);

            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(warehouseTaskRepository.findByAssignedUserIdAndStatusIn(1L, defaultStatuses, pageable)).thenReturn(page);
            when(warehouseTaskMapper.toResponseDto(task)).thenReturn(response);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getTasksByUserAndStatus("username", null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(warehouseTaskRepository).findByAssignedUserIdAndStatusIn(1L, defaultStatuses, pageable);
        }

        @Test
        void shouldUseDefaultStatusesWhenStatusesListIsEmpty() {
            User user = UserTestData.entityBuilder().id(1L).username("username").build();
            Page<WarehouseTask> emptyPage = Page.empty(pageable);

            when(userService.getUserEntityByUserName("username")).thenReturn(user);
            when(warehouseTaskRepository.findByAssignedUserIdAndStatusIn(1L, defaultStatuses, pageable)).thenReturn(emptyPage);

            Page<WarehouseTaskResponse> result = warehouseTaskService.getTasksByUserAndStatus("username", List.of(), pageable);

            assertThat(result.getContent()).isEmpty();
            verify(warehouseTaskRepository).findByAssignedUserIdAndStatusIn(1L, defaultStatuses, pageable);
            verifyNoInteractions(warehouseTaskMapper);
        }
    }
}