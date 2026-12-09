package ru.tsvetikov.warehouse.router.model.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Repository;
import ru.tsvetikov.warehouse.router.model.entity.WarehouseTask;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskStatus;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;

import java.util.List;
import java.util.Optional;

@Repository
public interface WarehouseTaskRepository extends JpaRepository<WarehouseTask, Long> {
    @Override
    @NonNull
    @EntityGraph(attributePaths = {"assignedUser", "product", "sourceLocation", "targetLocation", "order"})
    Page<WarehouseTask> findAll(@NonNull Pageable pageable);

    @Override
    @NonNull
    @EntityGraph(attributePaths = {
            "assignedUser",
            "product",
            "sourceLocation",
            "targetLocation",
            "order"
    })
    Optional<WarehouseTask> findById(@NonNull Long id);

    boolean existsByTaskNumber(String taskNumber);

    @Query("SELECT MAX(wt.id) FROM WarehouseTask wt")
    Optional<Long> findMaxId();

    @EntityGraph(attributePaths = {"assignedUser", "product", "sourceLocation", "targetLocation", "order"})
    Page<WarehouseTask> findByAssignedUserIdAndStatusIn(Long assignedUserId, List<WarehouseTaskStatus> statuses,
                                                        Pageable pageable);

    @EntityGraph(attributePaths = {"assignedUser", "product", "sourceLocation", "targetLocation", "order"})
    @Query("SELECT t FROM WarehouseTask t " +
           "LEFT JOIN t.product p " +
           "LEFT JOIN t.order o " +
           "WHERE LOWER(t.taskNumber) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(t.type) LIKE LOWER(CONCAT('%', :query, '%'))")
    Page<WarehouseTask> search(@Param("query") String query, Pageable pageable);

    @EntityGraph(attributePaths = {"assignedUser", "product", "sourceLocation", "targetLocation", "order"})
    Page<WarehouseTask> findByStatus(WarehouseTaskStatus status, Pageable pageable);

    @Query("SELECT t FROM WarehouseTask t WHERE t.order.orderNumber = :orderNumber AND t.type = :type")
    List<WarehouseTask> findByOrderNumberAndType(@Param("orderNumber") String orderNumber, @Param("type") WarehouseTaskType type);

    List<WarehouseTask> findByOrderOrderNumberAndStatusIn(String orderNumber, List<WarehouseTaskStatus> statuses);

    @EntityGraph(attributePaths = {"assignedUser", "product", "sourceLocation", "targetLocation", "order"})
    @Query("SELECT t FROM WarehouseTask t " +
           "LEFT JOIN t.product p " +
           "LEFT JOIN t.order o " +
           "WHERE t.status = :status AND (" +
           "LOWER(t.taskNumber) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
           "LOWER(p.sku) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
           "LOWER(o.orderNumber) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
           "LOWER(t.type) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<WarehouseTask> searchByStatus(@Param("status") WarehouseTaskStatus status,
                                       @Param("query") String query,
                                       Pageable pageable);
}
