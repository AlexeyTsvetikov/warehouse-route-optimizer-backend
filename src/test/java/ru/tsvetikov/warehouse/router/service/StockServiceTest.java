package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.response.StockResponse;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;
import ru.tsvetikov.warehouse.router.model.entity.WarehouseTask;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.model.mapper.StockMapper;
import ru.tsvetikov.warehouse.router.model.repository.StockRepository;
import ru.tsvetikov.warehouse.router.testdata.LocationTestData;
import ru.tsvetikov.warehouse.router.testdata.ProductTestData;
import ru.tsvetikov.warehouse.router.testdata.StockTestData;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class StockServiceTest {

    @Mock
    private StockRepository stockRepository;
    @Mock
    private StockMapper stockMapper;
    @Mock
    private ProductService productService;
    @Mock
    private LocationService locationService;

    @Mock
    private StockMutationService stockMutationService;

    @InjectMocks
    private StockService stockService;

    @Nested
    class GetByProduct {
        @Test
        void shouldReturnStockByProductId() {
            Long productId = 1L;
            Stock stock = StockTestData.entityBuilder().id(1L).build();
            StockResponse response = StockTestData.response();

            when(stockRepository.findByProductId(productId)).thenReturn(List.of(stock));
            when(stockMapper.toResponse(stock)).thenReturn(response);

            List<StockResponse> result = stockService.getByProduct(productId);

            assertThat(result).containsExactly(response);
            verify(stockRepository).findByProductId(productId);
        }

        @Test
        void shouldReturnEmptyListWhenNoStockFound() {
            when(stockRepository.findByProductId(99L)).thenReturn(List.of());

            List<StockResponse> result = stockService.getByProduct(99L);

            assertThat(result).isEmpty();
            verifyNoInteractions(stockMapper);
        }
    }

    @Nested
    class GetFiltered {
        @Test
        void shouldReturnPageOfStocksByLocationCodeAndQuery() {
            Pageable pageable = PageRequest.of(0, 10);
            Stock stock = StockTestData.entityBuilder().id(1L).build();
            StockResponse response = StockTestData.response();
            String locationCode = "PICK-01";
            String query = "query";
            Page<Stock> page = new PageImpl<>(List.of(stock), pageable, 1);

            when(stockRepository.findFiltered(eq(locationCode), eq(query), any(Pageable.class))).thenReturn(page);
            when(stockMapper.toResponse(stock)).thenReturn(response);

            Page<StockResponse> result = stockService.getFiltered(locationCode, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(stockRepository).findFiltered(eq(locationCode), eq(query), any(Pageable.class));
        }

        @Test
        void shouldUseEmptyStringsWhenFiltersAreNull() {
            Pageable pageable = PageRequest.of(0, 10);
            Stock stock = StockTestData.entityBuilder().id(1L).build();
            StockResponse response = StockTestData.response();
            Page<Stock> page = new PageImpl<>(List.of(stock), pageable, 1);

            when(stockRepository.findFiltered(eq(""), eq(""), any(Pageable.class))).thenReturn(page);
            when(stockMapper.toResponse(stock)).thenReturn(response);

            Page<StockResponse> result = stockService.getFiltered(null, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(stockRepository).findFiltered(eq(""), eq(""), any(Pageable.class));
        }
    }

    @Nested
    class ReserveStockNearest {
        @Test
        void shouldReserveStockNearest() {
            String productSku = "BRP-ENG-001";
            Integer quantity = 50;
            double fromX = 0.0;
            double fromY = 0.0;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock = StockTestData.entityBuilder().id(1L).quantity(100).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findAvailableByProductIdNearestFirst(product.getId(), fromX, fromY)).thenReturn(List.of(stock));

            stockService.reserveStockNearest(productSku, quantity, fromX, fromY);

            assertThat(stock.getReservedQuantity()).isEqualTo(50);
        }

        @Test
        void shouldReserveFromMultipleStocksWhenFirstIsNotEnough() {
            String productSku = "BRP-ENG-001";
            Integer quantity = 50;
            double fromX = 0.0;
            double fromY = 0.0;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).quantity(30).reservedQuantity(0).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).quantity(40).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findAvailableByProductIdNearestFirst(product.getId(), fromX, fromY)).thenReturn(List.of(stock1, stock2));

            stockService.reserveStockNearest(productSku, quantity, fromX, fromY);

            assertThat(stock1.getReservedQuantity()).isEqualTo(30);
            assertThat(stock2.getReservedQuantity()).isEqualTo(20);
        }

        @Test
        void shouldStopReservationWhenQuantityFullyCovered() {
            String productSku = "BRP-ENG-001";
            Integer quantity = 50;
            double fromX = 0.0;
            double fromY = 0.0;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).quantity(50).reservedQuantity(0).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).quantity(40).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findAvailableByProductIdNearestFirst(product.getId(), fromX, fromY)).thenReturn(List.of(stock1, stock2));

            stockService.reserveStockNearest(productSku, quantity, fromX, fromY);

            assertThat(stock1.getReservedQuantity()).isEqualTo(50);
            assertThat(stock2.getReservedQuantity()).isEqualTo(0);
        }

        @Test
        void shouldSkipStockWithNoAvailableQuantity() {
            String productSku = "BRP-ENG-001";
            Integer quantity = 50;
            double fromX = 0.0;
            double fromY = 0.0;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).quantity(0).reservedQuantity(0).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).quantity(90).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findAvailableByProductIdNearestFirst(product.getId(), fromX, fromY)).thenReturn(List.of(stock1, stock2));

            stockService.reserveStockNearest(productSku, quantity, fromX, fromY);

            assertThat(stock1.getReservedQuantity()).isEqualTo(0);
            assertThat(stock2.getReservedQuantity()).isEqualTo(50);
        }

        @Test
        void shouldThrowWhenNotAllQuantityReservedDueToInconsistentState() {
            String productSku = "BRP-ENG-001";
            Integer quantity = 50;
            double fromX = 0.0;
            double fromY = 0.0;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).quantity(30).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findAvailableByProductIdNearestFirst(product.getId(), fromX, fromY)).thenReturn(List.of(stock1));

            assertThatThrownBy(() -> stockService.reserveStockNearest(productSku, quantity, fromX, fromY))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);

            assertThat(stock1.getReservedQuantity()).isEqualTo(30);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockService.reserveStockNearest("BRP-ENG-001", quantity, 0.0, 0.0))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(productService, stockRepository);
        }
    }

    @Nested
    class CheckAvailability {
        @Test
        void shouldCheckAvailabilitySuccessfully() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.sumAvailableQuantityByProductId(product.getId())).thenReturn(100);

            stockService.checkAvailability(productSku, 50);

            verify(productService).getBySku(productSku);
            verify(stockRepository).sumAvailableQuantityByProductId(product.getId());
        }

        @Test
        void shouldThrowWhenNotEnoughAvailableStockOnCheckAvailability() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.sumAvailableQuantityByProductId(product.getId())).thenReturn(50);

            assertThatThrownBy(() -> stockService.checkAvailability(productSku, 100))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockService.checkAvailability("BRP-ENG-001", quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(productService, stockRepository);
        }
    }

    @Nested
    class ReleaseReserved {
        @Test
        void shouldReleaseReserved() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).reservedQuantity(30).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).reservedQuantity(40).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findReservedByProductIdFifoWithLock(product.getId())).thenReturn(List.of(stock1, stock2));

            stockService.releaseReserved(productSku, 50);

            assertThat(stock1.getReservedQuantity()).isEqualTo(0);
            assertThat(stock2.getReservedQuantity()).isEqualTo(20);
        }

        @Test
        void shouldStopReleasingWhenQuantityFullyReleased() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).reservedQuantity(30).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).reservedQuantity(40).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findReservedByProductIdFifoWithLock(product.getId())).thenReturn(List.of(stock1, stock2));

            stockService.releaseReserved(productSku, 30);

            assertThat(stock1.getReservedQuantity()).isEqualTo(0);
            assertThat(stock2.getReservedQuantity()).isEqualTo(40);
        }

        @Test
        void shouldSkipStockWithZeroReservedQuantity() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).reservedQuantity(0).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).reservedQuantity(40).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findReservedByProductIdFifoWithLock(product.getId())).thenReturn(List.of(stock1, stock2));

            stockService.releaseReserved(productSku, 30);

            assertThat(stock1.getReservedQuantity()).isEqualTo(0);
            assertThat(stock2.getReservedQuantity()).isEqualTo(10);
        }

        @Test
        void shouldThrowWhenReservedQuantityIsNotEnough() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock1 = StockTestData.entityBuilder().id(1L).reservedQuantity(30).build();
            Stock stock2 = StockTestData.entityBuilder().id(2L).reservedQuantity(40).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(stockRepository.findReservedByProductIdFifoWithLock(product.getId())).thenReturn(List.of(stock1, stock2));

            assertThatThrownBy(() -> stockService.releaseReserved(productSku, 100))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_RESERVED);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockService.releaseReserved("BRP-ENG-001", quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(productService, stockRepository);
        }
    }

    @Nested
    class FindAvailableStocksByProductSku {
        @Test
        void shouldReturnAvailableStocksByProductSku() {
            String productSku = "BRP-ENG-001";
            List<Stock> stocks = List.of(StockTestData.entityBuilder().id(1L).build());

            when(stockRepository.findAvailableByProductSku(productSku)).thenReturn(stocks);

            List<Stock> result = stockService.findAvailableStocksByProductSku(productSku);

            assertThat(result).isEqualTo(stocks);
            verify(stockRepository).findAvailableByProductSku(productSku);
        }
    }

    @Nested
    class ApplyTaskResult {
        @Test
        void shouldCallDecreaseStockWhenTaskIsPicking() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.PICKING)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .sourceLocation(LocationTestData.entityBuilder().code("A").build())
                    .build();
            Product product = task.getProduct();
            Location source = task.getSourceLocation();

            when(productService.getBySku(product.getSku())).thenReturn(product);
            when(locationService.getByCode(source.getCode())).thenReturn(source);

            stockService.applyTaskResult(task, 10);

            verify(stockMutationService).decreaseStock(product, source, 10);
        }

        @Test
        void shouldCallTransferStockWhenTaskIsMovement() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.MOVEMENT)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .sourceLocation(LocationTestData.entityBuilder().code("A").build())
                    .targetLocation(LocationTestData.entityBuilder().code("B").build())
                    .build();
            Product product = task.getProduct();
            Location source = task.getSourceLocation();
            Location target = task.getTargetLocation();

            when(productService.getBySku(product.getSku())).thenReturn(product);
            when(locationService.getByCode(source.getCode())).thenReturn(source);
            when(locationService.getByCode(target.getCode())).thenReturn(target);

            stockService.applyTaskResult(task, 5);

            verify(stockMutationService).transferStock(product, 5, source, target);
        }

        @Test
        void shouldThrowWhenPickingTaskHasNoSourceLocation() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.PICKING)
                    .product(ProductTestData.entityBuilder().build())
                    .build();

            assertThatThrownBy(() -> stockService.applyTaskResult(task, 10))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);
        }

        @Test
        void shouldCallIncreaseStockWhenTaskIsReceiving() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.RECEIVING)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .targetLocation(LocationTestData.entityBuilder().code("B").build())
                    .build();
            Product product = task.getProduct();
            Location target = task.getTargetLocation();

            when(productService.getBySku(product.getSku())).thenReturn(product);
            when(locationService.getByCode(target.getCode())).thenReturn(target);

            stockService.applyTaskResult(task, 20);

            verify(stockMutationService).increaseStock(product, target, 20);
        }

        @Test
        void shouldThrowWhenMovementTaskHasNoSourceLocation() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.MOVEMENT)
                    .product(ProductTestData.entityBuilder().build())
                    .targetLocation(LocationTestData.entityBuilder().code("B").build())
                    .build();

            assertThatThrownBy(() -> stockService.applyTaskResult(task, 5))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(locationService, stockMutationService);
        }

        @Test
        void shouldThrowWhenMovementTaskHasNoTargetLocation() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.MOVEMENT)
                    .product(ProductTestData.entityBuilder().build())
                    .sourceLocation(LocationTestData.entityBuilder().code("A").build())
                    .build();

            assertThatThrownBy(() -> stockService.applyTaskResult(task, 5))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(locationService, stockMutationService);
        }

        @Test
        void shouldThrowWhenReceivingTaskHasNoTargetLocation() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.RECEIVING)
                    .product(ProductTestData.entityBuilder().build())
                    .build();

            assertThatThrownBy(() -> stockService.applyTaskResult(task, 20))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_LOCATION_REQUIRED);

            verifyNoInteractions(locationService, stockMutationService);
        }

        @Test
        void shouldThrowWhenTaskTypeIsNull() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(null)
                    .product(ProductTestData.entityBuilder().build())
                    .build();

            assertThatThrownBy(() -> stockService.applyTaskResult(task, 10))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(TASK_UNSUPPORTED_TYPE);

            verifyNoInteractions(locationService, stockMutationService);
        }
    }

    @Nested
    class ApplyTaskCancellation {
        @Test
        void shouldReleaseReservedForPickingTask() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.PICKING)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .plannedQuantity(50)
                    .confirmedQuantity(20)
                    .build();

            Product product = task.getProduct();

            Stock stock = StockTestData.entityBuilder()
                    .id(1L)
                    .product(product)
                    .reservedQuantity(50)
                    .build();

            when(productService.getBySku(product.getSku())).thenReturn(product);
            when(stockRepository.findReservedByProductIdFifoWithLock(product.getId())).thenReturn(List.of(stock));

            stockService.applyTaskCancellation(task);

            assertThat(stock.getReservedQuantity()).isEqualTo(20);
            verify(stockRepository).findReservedByProductIdFifoWithLock(product.getId());
        }

        @Test
        void shouldReleaseFullPlannedQuantityWhenConfirmedIsNull() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.PICKING)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .plannedQuantity(50)
                    .confirmedQuantity(null)
                    .build();
            Product product = task.getProduct();
            Stock stock = StockTestData.entityBuilder()
                    .id(1L)
                    .product(product)
                    .reservedQuantity(50)
                    .build();

            when(productService.getBySku(product.getSku())).thenReturn(product);
            when(stockRepository.findReservedByProductIdFifoWithLock(product.getId())).thenReturn(List.of(stock));

            stockService.applyTaskCancellation(task);

            assertThat(stock.getReservedQuantity()).isZero();
        }

        @Test
        void shouldDoNothingWhenPickingTaskAlreadyFullyConfirmed() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.PICKING)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .plannedQuantity(50)
                    .confirmedQuantity(50)
                    .build();

            stockService.applyTaskCancellation(task);

            verifyNoInteractions(productService, stockRepository);
        }

        @Test
        void shouldDoNothingWhenTaskIsNotPicking() {
            WarehouseTask task = WarehouseTask.builder()
                    .type(WarehouseTaskType.RECEIVING)
                    .product(ProductTestData.entityBuilder().id(1L).build())
                    .plannedQuantity(50)
                    .confirmedQuantity(0)
                    .build();

            stockService.applyTaskCancellation(task);

            verifyNoInteractions(productService, stockRepository);
        }
    }
}