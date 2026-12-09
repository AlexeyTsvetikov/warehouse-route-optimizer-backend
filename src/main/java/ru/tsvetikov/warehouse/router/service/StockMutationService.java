package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;
import ru.tsvetikov.warehouse.router.model.repository.StockRepository;

import java.time.Instant;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockMutationService {

    private final StockRepository stockRepository;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    @Retryable(retryFor = DataIntegrityViolationException.class)
    public void increaseStock(Product product, Location location, Integer quantity) {
        validateQuantity(quantity);
        log.debug("Increasing stock: {} @ {} +{}", product.getSku(), location.getCode(), quantity);

        Stock stock = findOrCreateStockWithLock(product, location);
        stock.setQuantity(stock.getQuantity() + quantity);

        log.info("Increased stock: {} @ {} +{}. New total: {}",
                product.getSku(), location.getCode(), quantity, stock.getQuantity());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void decreaseStock(Product product, Location location, Integer quantity) {
        validateQuantity(quantity);

        Stock stock = findStockWithLock(product, location);

        int fromReserve = Math.min(stock.getReservedQuantity(), quantity);
        int fromAvailable = quantity - fromReserve;

        if (fromAvailable > stock.getQuantity() - stock.getReservedQuantity()) {
            throw new BusinessException(STOCK_INSUFFICIENT_AVAILABLE,
                    String.format("Not enough available stock. Available: %d, Requested: %d",
                            stock.getQuantity() - stock.getReservedQuantity(), fromAvailable));
        }

        stock.setReservedQuantity(stock.getReservedQuantity() - fromReserve);
        stock.setQuantity(stock.getQuantity() - quantity);

        log.info("Decreased stock: {} @ {} -{} (from reserve: {}, new total: {}, new reserved: {})",
                product.getSku(), location.getCode(), quantity, fromReserve, stock.getQuantity(), stock.getReservedQuantity());
    }

    @Transactional(timeout = 5)
    public void transferStock(Product product, Integer quantity, Location fromLoc, Location toLoc) {
        validateTransfer(fromLoc.getCode(), toLoc.getCode(), quantity);

        boolean lockFromFirst = fromLoc.getId().compareTo(toLoc.getId()) < 0;

        Stock stockFrom, stockTo;
        if (lockFromFirst) {
            stockFrom = findStockWithLock(product, fromLoc);
            stockTo = findOrCreateStockWithLock(product, toLoc);
        } else {
            stockTo = findOrCreateStockWithLock(product, toLoc);
            stockFrom = findStockWithLock(product, fromLoc);
        }

        int availableForTransfer = stockFrom.getQuantity() - stockFrom.getReservedQuantity();
        if (availableForTransfer < quantity) {
            throw new BusinessException(STOCK_INSUFFICIENT_AVAILABLE,
                    String.format("Not enough available stock in %s. Available: %d, Requested: %d",
                            fromLoc.getCode(), availableForTransfer, quantity));
        }

        stockFrom.setQuantity(stockFrom.getQuantity() - quantity);
        stockTo.setQuantity(stockTo.getQuantity() + quantity);

        log.info("Transferred {} units of {} from {} to {}", quantity, product.getSku(), fromLoc.getCode(), toLoc.getCode());
    }

    private Stock findStockWithLock(Product product, Location location) {
        return stockRepository.findByProductAndLocationWithLock(product, location)
                .orElseThrow(() -> new BusinessException(STOCK_NOT_FOUND,
                        String.format("Stock not found at location %s", location.getCode())));
    }

    private Stock findOrCreateStockWithLock(Product product, Location location) {
        return stockRepository.findByProductAndLocationWithLock(product, location)
                .orElseGet(() -> createStockWithRetry(product, location));
    }

    private Stock createStockWithRetry(Product product, Location location) {
        try {
            Stock newStock = new Stock();
            newStock.setProduct(product);
            newStock.setLocation(location);
            newStock.setQuantity(0);
            newStock.setReservedQuantity(0);
            newStock.setInboundDate(Instant.now());
            return stockRepository.saveAndFlush(newStock);
        } catch (DataIntegrityViolationException e) {
            return stockRepository.findByProductAndLocationWithLock(product, location)
                    .orElseThrow(() -> {
                        log.warn("Stock disappeared after race condition at {}", location.getCode());
                        return new BusinessException(STOCK_CONCURRENT_CONFLICT);
                    });
        }
    }

    private void validateQuantity(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new BusinessException(STOCK_INVALID_QUANTITY,
                    String.format("Quantity must be positive, got: %s", quantity));
        }
    }

    private void validateTransfer(String fromCode, String toCode, Integer quantity) {
        if (fromCode.equals(toCode)) {
            throw new BusinessException(STOCK_SAME_LOCATION,
                    String.format("Source and destination locations cannot be same: %s", fromCode));
        }
        validateQuantity(quantity);
    }
}
