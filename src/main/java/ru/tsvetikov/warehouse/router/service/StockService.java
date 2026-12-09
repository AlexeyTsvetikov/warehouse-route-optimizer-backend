package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;
import ru.tsvetikov.warehouse.router.model.entity.WarehouseTask;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.model.repository.StockRepository;
import ru.tsvetikov.warehouse.router.model.dto.response.StockResponse;
import ru.tsvetikov.warehouse.router.model.mapper.StockMapper;

import java.util.List;
import java.util.stream.Collectors;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockService {

    private final StockRepository stockRepository;
    private final ProductService productService;
    private final LocationService locationService;
    private final StockMapper stockMapper;
    private final StockMutationService stockMutationService;

    @Transactional(readOnly = true)
    public List<StockResponse> getByProduct(Long productId) {
        return stockRepository.findByProductId(productId).stream()
                .map(stockMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<StockResponse> getFiltered(String locationCode, String search, Pageable pageable) {
        String loc = (locationCode != null) ? locationCode : "";
        String query = (search != null) ? search : "";
        return stockRepository.findFiltered(loc, query, pageable).map(stockMapper::toResponse);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reserveStockNearest(String productSku, Integer quantity, double fromX, double fromY) {
        validateQuantity(quantity);

        Product product = productService.getBySku(productSku);

        List<Stock> stocks = stockRepository.findAvailableByProductIdNearestFirst(product.getId(), fromX, fromY);

        int remaining = quantity;
        for (Stock stock : stocks) {
            if (remaining <= 0) break;
            int available = stock.getAvailableQuantity();
            if (available > 0) {
                int toReserve = Math.min(available, remaining);
                stock.setReservedQuantity(stock.getReservedQuantity() + toReserve);
                remaining -= toReserve;
            }
        }

        if (remaining > 0) {
            throw new BusinessException(STOCK_INSUFFICIENT_AVAILABLE,
                    String.format("Failed to reserve full quantity for %s. Missing: %d", productSku, remaining));
        }

        log.info("Reserved {} items of {} (nearest first)", quantity, productSku);
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public void checkAvailability(String productSku, Integer requiredQuantity) {
        validateQuantity(requiredQuantity);
        Product product = productService.getBySku(productSku);
        int totalAvailable = stockRepository.sumAvailableQuantityByProductId(product.getId());

        if (totalAvailable < requiredQuantity) {
            throw new BusinessException(STOCK_INSUFFICIENT_AVAILABLE,
                    String.format("Not enough available stock for product %s. Required: %d, Available: %d",
                            productSku, requiredQuantity, totalAvailable));
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void releaseReserved(String productSku, Integer quantity) {
        validateQuantity(quantity);
        Product product = productService.getBySku(productSku);

        List<Stock> stocks = stockRepository.findReservedByProductIdFifoWithLock(product.getId());

        int totalReserved = stocks.stream().mapToInt(Stock::getReservedQuantity).sum();
        if (totalReserved < quantity) {
            throw new BusinessException(STOCK_INSUFFICIENT_RESERVED,
                    String.format("Not enough reserved stock to release for product %s. Available reserved: %d, Requested: %d",
                            productSku, totalReserved, quantity));
        }

        int remaining = quantity;
        for (Stock stock : stocks) {
            if (remaining <= 0) break;
            int reserved = stock.getReservedQuantity();
            if (reserved > 0) {
                int toRelease = Math.min(reserved, remaining);
                stock.setReservedQuantity(stock.getReservedQuantity() - toRelease);
                remaining -= toRelease;
            }
        }

        log.info("Released {} reserved items of {}", quantity, productSku);
    }

    @Transactional
    public void applyTaskResult(WarehouseTask task, Integer confirmedQuantity) {
        String productSku = task.getProduct().getSku();

        Product product = productService.getBySku(productSku);

        switch (task.getType()) {
            case PICKING -> {
                if (task.getSourceLocation() == null) throw new BusinessException(TASK_LOCATION_REQUIRED);
                Location source = locationService.getByCode(task.getSourceLocation().getCode());
                stockMutationService.decreaseStock(product, source, confirmedQuantity);
            }
            case MOVEMENT -> {
                if (task.getSourceLocation() == null || task.getTargetLocation() == null)
                    throw new BusinessException(TASK_LOCATION_REQUIRED);
                Location source = locationService.getByCode(task.getSourceLocation().getCode());
                Location target = locationService.getByCode(task.getTargetLocation().getCode());
                stockMutationService.transferStock(product, confirmedQuantity, source, target);
            }
            case RECEIVING -> {
                if (task.getTargetLocation() == null) throw new BusinessException(TASK_LOCATION_REQUIRED);
                Location target = locationService.getByCode(task.getTargetLocation().getCode());
                stockMutationService.increaseStock(product, target, confirmedQuantity);
            }
            case null, default -> throw new BusinessException(TASK_UNSUPPORTED_TYPE);
        }
    }

    @Transactional
    public void applyTaskCancellation(WarehouseTask task) {
        if (task.getType() == WarehouseTaskType.PICKING) {
            Integer confirmed = task.getConfirmedQuantity() != null ? task.getConfirmedQuantity() : 0;
            int reservedQuantity = task.getPlannedQuantity() - confirmed;
            if (reservedQuantity > 0) {
                releaseReserved(task.getProduct().getSku(), reservedQuantity);
                log.info("Released reserved stock for canceled PICKING task: product {}, quantity {}",
                        task.getProduct().getSku(), reservedQuantity);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<Stock> findAvailableStocksByProductSku(String productSku) {
        return stockRepository.findAvailableByProductSku(productSku);
    }

    private void validateQuantity(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new BusinessException(STOCK_INVALID_QUANTITY,
                    String.format("Quantity must be positive, got: %s", quantity));
        }
    }
}