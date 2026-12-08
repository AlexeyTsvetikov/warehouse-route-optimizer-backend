package ru.tsvetikov.warehouse.router.model.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.entity.Stock;

import java.util.List;
import java.util.Optional;

public interface StockRepository extends JpaRepository<Stock, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"product", "location"})
    @Query("SELECT s FROM Stock s WHERE s.product = :product AND s.location = :location")
    Optional<Stock> findByProductAndLocationWithLock(@Param("product") Product product,
                                                     @Param("location") Location location);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Stock s JOIN s.location l WHERE s.product.id = :productId " +
           "AND l.isActive = true " +
           "AND s.quantity > s.reservedQuantity " +
           "ORDER BY (ABS(l.coordX - :fromX) + ABS(l.coordY - :fromY)) ASC")
    List<Stock> findAvailableByProductIdNearestFirst(@Param("productId") Long productId,
                                                     @Param("fromX") double fromX,
                                                     @Param("fromY") double fromY);

    @EntityGraph(attributePaths = {"product", "location"})
    List<Stock> findByProductId(Long productId);

    @EntityGraph(attributePaths = {"product", "location"})
    @Query("SELECT s FROM Stock s WHERE (:locationCode = '' OR s.location.code = :locationCode) AND " +
           "(:search = '' OR LOWER(s.product.sku) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<Stock> findFiltered(@Param("locationCode") String locationCode, @Param("search") String search, Pageable pageable);

    @Query("SELECT COALESCE(SUM(s.quantity - s.reservedQuantity), 0) FROM Stock s WHERE s.product.id = :productId")
    int sumAvailableQuantityByProductId(@Param("productId") Long productId);

    @Query("SELECT s FROM Stock s JOIN s.location l " +
           "WHERE s.product.sku = :sku " +
           "AND l.isActive = true " +
           "AND s.quantity > s.reservedQuantity")
    List<Stock> findAvailableByProductSku(@Param("sku") String sku);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Stock s WHERE s.product.id = :productId AND s.reservedQuantity > 0 ORDER BY s.inboundDate ASC")
    List<Stock> findReservedByProductIdFifoWithLock(@Param("productId") Long productId);
}
