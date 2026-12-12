package ru.tsvetikov.warehouse.router.model.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.enums.LocationType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;


@Repository
public interface LocationRepository extends JpaRepository<Location, Long> {

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    Page<Location> findAllByIsActiveTrue(Pageable pageable);

    Optional<Location> findByIdAndIsActiveTrue(Long id);

    Optional<Location> findByCodeIgnoreCaseAndIsActiveTrue(String code);

    @Query("SELECT l FROM Location l WHERE (LOWER(l.code) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(l.type) LIKE LOWER(CONCAT('%', :query, '%'))) AND l.isActive = true")  // FIX
    Page<Location> searchActive(@Param("query") String query, Pageable pageable);

    List<Location> findByType(LocationType locationType);

    List<Location> findByCodeInIgnoreCase(Collection<String> codes);

    Page<Location> findAllByTypeAndIsActiveTrue(LocationType type, Pageable pageable);

    @Query("SELECT l FROM Location l WHERE l.isActive = true AND l.type = :type AND " +
           "(LOWER(l.code) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
           "LOWER(l.description) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<Location> searchActiveByType(@Param("type") LocationType type,
                                      @Param("query") String query,
                                      Pageable pageable);
}
