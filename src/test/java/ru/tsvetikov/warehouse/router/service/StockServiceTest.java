package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.response.StockResponse;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;
import ru.tsvetikov.warehouse.router.model.mapper.StockMapper;
import ru.tsvetikov.warehouse.router.model.repository.StockRepository;
import ru.tsvetikov.warehouse.router.testdata.LocationTestData;
import ru.tsvetikov.warehouse.router.testdata.ProductTestData;
import ru.tsvetikov.warehouse.router.testdata.StockTestData;

import java.util.List;
import java.util.Optional;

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
    class IncreaseStock {
        @Test
        void shouldIncreaseStock() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 100;
            Stock stock = StockTestData.entityBuilder().id(1L).build();
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockService.increaseStock(productSku, locationCode, quantity);

            assertThat(stock.getQuantity()).isEqualTo(200);
        }

        @Test
        void shouldCreateNewStockEntityWhenStockNotFound() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 100;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.empty());
            when(stockRepository.saveAndFlush(any(Stock.class))).thenAnswer(invocation -> invocation.getArgument(0));

            stockService.increaseStock(productSku, locationCode, quantity);

            ArgumentCaptor<Stock> captor = ArgumentCaptor.forClass(Stock.class);
            verify(stockRepository).saveAndFlush(captor.capture());

            Stock saved = captor.getValue();
            assertThat(saved.getQuantity()).isEqualTo(100);
            assertThat(saved.getProduct()).isEqualTo(product);
            assertThat(saved.getLocation()).isEqualTo(location);
        }

        @Test
        void shouldReturnExistingStockWhenCreationFails() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 100;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock existingStock = StockTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location))
                    .thenReturn(Optional.empty())
                    .thenReturn(Optional.of(existingStock));
            when(stockRepository.saveAndFlush(any(Stock.class)))
                    .thenThrow(new DataIntegrityViolationException("unique constraint"));

            stockService.increaseStock(productSku, locationCode, quantity);

            assertThat(existingStock.getQuantity()).isEqualTo(200);
            verify(stockRepository, times(2)).findByProductAndLocationWithLock(product, location);
        }

        @Test
        void shouldThrowWhenConcurrentStockCreationFails() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 100;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.empty());
            when(stockRepository.saveAndFlush(any(Stock.class)))
                    .thenThrow(new DataIntegrityViolationException("unique constraint"));

            assertThatThrownBy(() -> stockService.increaseStock(productSku, locationCode, quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_CONCURRENT_CONFLICT);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockService.increaseStock("BRP-ENG-001", "PICK-01", quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(productService, locationService, stockRepository);
        }
    }

    @Nested
    class DecreaseStock {
        @Test
        void shouldDecreaseStock() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 100;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock = StockTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockService.decreaseStock(productSku, locationCode, quantity);

            assertThat(stock.getQuantity()).isEqualTo(0);
        }

        @Test
        void shouldDecreaseStockFromReservedFirst() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 70;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock = StockTestData.entityBuilder().id(1L).reservedQuantity(50).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockService.decreaseStock(productSku, locationCode, quantity);

            assertThat(stock.getQuantity()).isEqualTo(30);
            assertThat(stock.getReservedQuantity()).isZero();
        }

        @Test
        void shouldThrowWhenStockNotFound() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 100;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).code(locationCode).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockService.decreaseStock(productSku, locationCode, quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_NOT_FOUND);
        }

        @Test
        void shouldThrowWhenNotEnoughAvailableStock() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Integer quantity = 150;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Stock stock = StockTestData.entityBuilder().id(1L).reservedQuantity(50).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            assertThatThrownBy(() -> stockService.decreaseStock(productSku, locationCode, quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockService.decreaseStock("BRP-ENG-001", "PICK-01", quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(productService, locationService, stockRepository);
        }

        @Test
        void shouldDecreaseOnlyFromReservedWhenQuantityIsLessThanReserved() {
            String productSku = "BRP-ENG-001";
            String locationCode = "PICK-01";
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();
            Stock stock = StockTestData.entityBuilder().id(1L).quantity(100).reservedQuantity(50).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(locationCode)).thenReturn(location);
            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockService.decreaseStock(productSku, locationCode, 30);

            assertThat(stock.getQuantity()).isEqualTo(70);
            assertThat(stock.getReservedQuantity()).isEqualTo(20);
        }
    }

    @Nested
    class TransferStock {
        @Test
        void shouldTransferStock() {
            String productSku = "BRP-ENG-001";
            String fromLocationCode = "A";
            String toLocationCode = "B";
            Integer quantity = 50;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location locA = LocationTestData.entityBuilder().id(1L).code(fromLocationCode).build();
            Location locB = LocationTestData.entityBuilder().id(2L).code(toLocationCode).build();
            Stock stockA = StockTestData.entityBuilder().id(1L).location(locA).quantity(100).reservedQuantity(0).build();
            Stock stockB = StockTestData.entityBuilder().id(2L).location(locB).quantity(0).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(fromLocationCode)).thenReturn(locA);
            when(locationService.getByCode(toLocationCode)).thenReturn(locB);
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            stockService.transferStock(productSku, quantity, fromLocationCode, toLocationCode);

            assertThat(stockA.getQuantity()).isEqualTo(50);
            assertThat(stockB.getQuantity()).isEqualTo(50);
        }

        @Test
        void shouldTransferStockWhenFromLocationHasGreaterId() {
            String productSku = "BRP-ENG-001";
            String fromLocationCode = "A";
            String toLocationCode = "B";
            Integer quantity = 50;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location locA = LocationTestData.entityBuilder().id(2L).code(fromLocationCode).build();
            Location locB = LocationTestData.entityBuilder().id(1L).code(toLocationCode).build();
            Stock stockA = StockTestData.entityBuilder().id(1L).location(locA).quantity(100).reservedQuantity(0).build();
            Stock stockB = StockTestData.entityBuilder().id(2L).location(locB).quantity(0).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(fromLocationCode)).thenReturn(locA);
            when(locationService.getByCode(toLocationCode)).thenReturn(locB);
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            stockService.transferStock(productSku, quantity, fromLocationCode, toLocationCode);

            assertThat(stockA.getQuantity()).isEqualTo(50);
            assertThat(stockB.getQuantity()).isEqualTo(50);
        }

        @Test
        void shouldCreateNewStockEntityWhenStockOnDestLocationNotFound() {
            String productSku = "BRP-ENG-001";
            String fromLocationCode = "A";
            String toLocationCode = "B";
            Integer quantity = 50;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location locA = LocationTestData.entityBuilder().id(1L).code(fromLocationCode).build();
            Location locB = LocationTestData.entityBuilder().id(2L).code(toLocationCode).build();
            Stock stockA = StockTestData.entityBuilder().id(1L).location(locA).quantity(100).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(fromLocationCode)).thenReturn(locA);
            when(locationService.getByCode(toLocationCode)).thenReturn(locB);
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.empty());
            when(stockRepository.saveAndFlush(any(Stock.class))).thenAnswer(invocation -> invocation.getArgument(0));

            stockService.transferStock(productSku, quantity, fromLocationCode, toLocationCode);

            ArgumentCaptor<Stock> captor = ArgumentCaptor.forClass(Stock.class);
            verify(stockRepository).saveAndFlush(captor.capture());

            Stock saved = captor.getValue();
            assertThat(saved.getQuantity()).isEqualTo(50);
            assertThat(saved.getProduct()).isEqualTo(product);
            assertThat(saved.getLocation()).isEqualTo(locB);
            assertThat(stockA.getQuantity()).isEqualTo(50);
        }

        @Test
        void shouldThrowWhenNotEnoughAvailableStockOnTransfer() {
            String productSku = "BRP-ENG-001";
            String fromLocationCode = "A";
            String toLocationCode = "B";
            Integer quantity = 150;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location locA = LocationTestData.entityBuilder().id(1L).code(fromLocationCode).build();
            Location locB = LocationTestData.entityBuilder().id(2L).code(toLocationCode).build();
            Stock stockA = StockTestData.entityBuilder().id(1L).location(locA).quantity(100).reservedQuantity(0).build();
            Stock stockB = StockTestData.entityBuilder().id(2L).location(locB).quantity(0).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(fromLocationCode)).thenReturn(locA);
            when(locationService.getByCode(toLocationCode)).thenReturn(locB);
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            assertThatThrownBy(() -> stockService.transferStock(productSku, quantity, fromLocationCode, toLocationCode))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
        }

        @Test
        void shouldThrowWhenFromLocationIsTheSameAsTargetLocation() {
            assertThatThrownBy(() -> stockService.transferStock("BRP-ENG-001", 100, "A", "A"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_SAME_LOCATION);

            verifyNoInteractions(productService, locationService, stockRepository);
        }

        @Test
        void shouldThrowWhenStockNotFoundAtLocation() {
            String productSku = "BRP-ENG-001";
            String fromLocationCode = "A";
            String toLocationCode = "B";
            Integer quantity = 50;
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location locA = LocationTestData.entityBuilder().id(1L).code(fromLocationCode).build();
            Location locB = LocationTestData.entityBuilder().id(2L).code(toLocationCode).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode(fromLocationCode)).thenReturn(locA);
            when(locationService.getByCode(toLocationCode)).thenReturn(locB);
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockService.transferStock(productSku, quantity, fromLocationCode, toLocationCode))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_NOT_FOUND);

            verify(stockRepository, never()).findByProductAndLocationWithLock(product, locB);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockService.transferStock("BRP-ENG-001", quantity, "A", "B"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(productService, locationService, stockRepository);
        }

        @Test
        void shouldThrowWhenAvailableStockIsLessThanQuantityDueToReserve() {
            String productSku = "BRP-ENG-001";
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();
            Stock stockA = StockTestData.entityBuilder().id(1L).location(locA).quantity(100).reservedQuantity(60).build();
            Stock stockB = StockTestData.entityBuilder().id(2L).location(locB).quantity(0).reservedQuantity(0).build();

            when(productService.getBySku(productSku)).thenReturn(product);
            when(locationService.getByCode("A")).thenReturn(locA);
            when(locationService.getByCode("B")).thenReturn(locB);
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            assertThatThrownBy(() -> stockService.transferStock(productSku, 50, "A", "B"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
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
}