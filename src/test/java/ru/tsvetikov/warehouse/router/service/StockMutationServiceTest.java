package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;
import ru.tsvetikov.warehouse.router.model.repository.StockRepository;
import ru.tsvetikov.warehouse.router.testdata.LocationTestData;
import ru.tsvetikov.warehouse.router.testdata.ProductTestData;
import ru.tsvetikov.warehouse.router.testdata.StockTestData;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class StockMutationServiceTest {

    @Mock
    private StockRepository stockRepository;
    @InjectMocks
    private StockMutationService stockMutationService;

    @Nested
    class IncreaseStock {
        @Test
        void shouldIncreaseStock() {
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();
            Stock stock = StockTestData.entityBuilder().id(1L).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockMutationService.increaseStock(product, location, 100);

            assertThat(stock.getQuantity()).isEqualTo(200);
        }

        @Test
        void shouldCreateNewStockEntityWhenStockNotFound() {
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.empty());
            when(stockRepository.saveAndFlush(any(Stock.class))).thenAnswer(invocation -> invocation.getArgument(0));

            stockMutationService.increaseStock(product, location, 100);

            ArgumentCaptor<Stock> captor = ArgumentCaptor.forClass(Stock.class);
            verify(stockRepository).saveAndFlush(captor.capture());
            Stock saved = captor.getValue();

            assertThat(saved.getProduct()).isEqualTo(product);
            assertThat(saved.getLocation()).isEqualTo(location);
            assertThat(saved.getQuantity()).isEqualTo(100);
        }

        @Test
        void shouldReturnExistingStockWhenCreationFails() {
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();
            Stock existingStock = StockTestData.entityBuilder().id(1L).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location))
                    .thenReturn(Optional.empty())
                    .thenReturn(Optional.of(existingStock));
            when(stockRepository.saveAndFlush(any(Stock.class)))
                    .thenThrow(new DataIntegrityViolationException("unique constraint"));

            stockMutationService.increaseStock(product, location, 100);

            assertThat(existingStock.getQuantity()).isEqualTo(200);
            verify(stockRepository, times(2)).findByProductAndLocationWithLock(product, location);
        }

        @Test
        void shouldThrowWhenConcurrentStockCreationFails() {
            Product product = ProductTestData.entityBuilder().id(1L).build();
            Location location = LocationTestData.entityBuilder().id(1L).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.empty());
            when(stockRepository.saveAndFlush(any(Stock.class))).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> stockMutationService.increaseStock(product, location, 100))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_CONCURRENT_CONFLICT);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            assertThatThrownBy(() -> stockMutationService.increaseStock(ProductTestData.entityBuilder().build(), LocationTestData.entityBuilder().build(), quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(stockRepository);
        }
    }

    @Nested
    class DecreaseStock {
        @Test
        void shouldDecreaseStock() {
            Product product = ProductTestData.entityBuilder().build();
            Location location = LocationTestData.entityBuilder().build();
            Stock stock = StockTestData.entityBuilder().quantity(100).reservedQuantity(0).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockMutationService.decreaseStock(product, location, 100);

            assertThat(stock.getQuantity()).isEqualTo(0);
        }

        @Test
        void shouldDecreaseOnlyFromReservedWhenQuantityIsLessThanReserved() {
            Product product = ProductTestData.entityBuilder().build();
            Location location = LocationTestData.entityBuilder().build();
            Stock stock = StockTestData.entityBuilder().quantity(100).reservedQuantity(50).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockMutationService.decreaseStock(product, location, 30);

            assertThat(stock.getQuantity()).isEqualTo(70);
            assertThat(stock.getReservedQuantity()).isEqualTo(20);
        }

        @Test
        void shouldThrowWhenStockNotFound() {
            Product product = ProductTestData.entityBuilder().build();
            Location location = LocationTestData.entityBuilder().code("PICK-01").build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockMutationService.decreaseStock(product, location, 100))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_NOT_FOUND);
        }

        @Test
        void shouldThrowWhenNotEnoughAvailableStock() {
            Product product = ProductTestData.entityBuilder().build();
            Location location = LocationTestData.entityBuilder().build();
            Stock stock = StockTestData.entityBuilder().quantity(100).reservedQuantity(50).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            assertThatThrownBy(() -> stockMutationService.decreaseStock(product, location, 150))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
        }

        @Test
        void shouldDecreaseStockFromReservedFirst() {
            Product product = ProductTestData.entityBuilder().build();
            Location location = LocationTestData.entityBuilder().build();
            Stock stock = StockTestData.entityBuilder().quantity(100).reservedQuantity(50).build();

            when(stockRepository.findByProductAndLocationWithLock(product, location)).thenReturn(Optional.of(stock));

            stockMutationService.decreaseStock(product, location, 70);

            assertThat(stock.getQuantity()).isEqualTo(30);
            assertThat(stock.getReservedQuantity()).isZero();
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            Product product = ProductTestData.entityBuilder().build();
            Location location = LocationTestData.entityBuilder().build();

            assertThatThrownBy(() -> stockMutationService.decreaseStock(product, location, quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(stockRepository);
        }
    }

    @Nested
    class TransferStock {
        @Test
        void shouldTransferStock() {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();
            Stock stockA = StockTestData.entityBuilder().location(locA).quantity(100).reservedQuantity(0).build();
            Stock stockB = StockTestData.entityBuilder().location(locB).quantity(0).reservedQuantity(0).build();

            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            stockMutationService.transferStock(product, 50, locA, locB);

            assertThat(stockA.getQuantity()).isEqualTo(50);
            assertThat(stockB.getQuantity()).isEqualTo(50);
        }

        @Test
        void shouldCreateNewStockEntityWhenStockOnDestLocationNotFound() {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();
            Stock stockA = StockTestData.entityBuilder().location(locA).quantity(100).reservedQuantity(0).build();

            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.empty());
            when(stockRepository.saveAndFlush(any(Stock.class))).thenAnswer(invocation -> invocation.getArgument(0));

            stockMutationService.transferStock(product, 50, locA, locB);

            ArgumentCaptor<Stock> captor = ArgumentCaptor.forClass(Stock.class);
            verify(stockRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getQuantity()).isEqualTo(50);
        }

        @Test
        void shouldThrowWhenNotEnoughAvailableStockOnTransfer() {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();
            Stock stockA = StockTestData.entityBuilder().location(locA).quantity(100).reservedQuantity(0).build();
            Stock stockB = StockTestData.entityBuilder().location(locB).quantity(0).reservedQuantity(0).build();

            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            assertThatThrownBy(() -> stockMutationService.transferStock(product, 150, locA, locB))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
        }

        @Test
        void shouldThrowWhenFromLocationIsTheSameAsTargetLocation() {
            assertThatThrownBy(() -> stockMutationService.transferStock(
                    ProductTestData.entityBuilder().build(), 100,
                    LocationTestData.entityBuilder().code("A").build(),
                    LocationTestData.entityBuilder().code("A").build()))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_SAME_LOCATION);
        }


        @Test
        void shouldThrowWhenStockNotFoundAtSourceLocation() {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();

            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockMutationService.transferStock(product, 50, locA, locB))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_NOT_FOUND);

            verify(stockRepository, never()).findByProductAndLocationWithLock(product, locB);
        }

        @Test
        void shouldThrowWhenAvailableStockIsLessThanQuantityDueToReserve() {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();
            Stock stockA = StockTestData.entityBuilder().location(locA).quantity(100).reservedQuantity(60).build();
            Stock stockB = StockTestData.entityBuilder().location(locB).quantity(0).reservedQuantity(0).build();

            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));
            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));

            assertThatThrownBy(() -> stockMutationService.transferStock(product, 50, locA, locB))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INSUFFICIENT_AVAILABLE);
        }

        @Test
        void shouldTransferStockWhenFromLocationHasGreaterId() {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(2L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(1L).code("B").build();
            Stock stockA = StockTestData.entityBuilder().location(locA).quantity(100).reservedQuantity(0).build();
            Stock stockB = StockTestData.entityBuilder().location(locB).quantity(0).reservedQuantity(0).build();

            when(stockRepository.findByProductAndLocationWithLock(product, locB)).thenReturn(Optional.of(stockB));
            when(stockRepository.findByProductAndLocationWithLock(product, locA)).thenReturn(Optional.of(stockA));

            stockMutationService.transferStock(product, 50, locA, locB);

            assertThat(stockA.getQuantity()).isEqualTo(50);
            assertThat(stockB.getQuantity()).isEqualTo(50);

            InOrder inOrder = inOrder(stockRepository);
            inOrder.verify(stockRepository).findByProductAndLocationWithLock(product, locB);
            inOrder.verify(stockRepository).findByProductAndLocationWithLock(product, locA);
        }

        @ParameterizedTest(name = "[{index}] quantity = {0}")
        @NullSource
        @ValueSource(ints = {-10, 0})
        void shouldThrowWhenQuantityIsInvalid(Integer quantity) {
            Product product = ProductTestData.entityBuilder().build();
            Location locA = LocationTestData.entityBuilder().id(1L).code("A").build();
            Location locB = LocationTestData.entityBuilder().id(2L).code("B").build();

            assertThatThrownBy(() -> stockMutationService.transferStock(product, quantity, locA, locB))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(STOCK_INVALID_QUANTITY);

            verifyNoInteractions(stockRepository);
        }
    }
}
