package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.request.LocationPatchRequest;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.repository.LocationRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.LocationRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.LocationResponse;
import ru.tsvetikov.warehouse.router.model.enums.LocationType;
import ru.tsvetikov.warehouse.router.model.mapper.LocationMapper;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class LocationService {

    private final LocationRepository locationRepository;
    private final LocationMapper locationMapper;

    @Transactional(readOnly = true)
    public Location getByCode(String code) {
        String normalized = normalizeCode(code);
        return locationRepository.findByCodeIgnoreCaseAndIsActiveTrue(normalized)
                .orElseThrow(() -> new BusinessException(LOCATION_NOT_FOUND,
                        String.format("Location with code '%s' not found", normalized)));
    }

    @Transactional(readOnly = true)
    public List<Location> findByType(LocationType type) {
        return locationRepository.findByType(type);
    }

    @Transactional(readOnly = true)
    public Map<String, Location> getLocationsByCodes(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Map.of();
        }
        return locationRepository.findByCodeInIgnoreCase(codes).stream()
                .collect(Collectors.toMap(
                        loc -> loc.getCode().toUpperCase(Locale.ROOT),
                        Function.identity(),
                        (existing, replacement) -> existing));
    }

    @Transactional
    public LocationResponse create(LocationRequest request) {
        String code = normalizeCode(request.code());
        checkCodeUniqueness(code);

        Location location = locationMapper.toEntity(request);
        location.setCode(code);

        return saveOrThrowDuplicate(location, code);
    }

    @Transactional(readOnly = true)
    public LocationResponse getById(Long id) {
        Location location = locationRepository.findByIdAndIsActiveTrue(id)
                .orElseThrow(() -> new BusinessException(LOCATION_NOT_FOUND,
                        String.format("Location with id %d not found", id)));
        return locationMapper.toResponseDto(location);
    }

    @Transactional(readOnly = true)
    public Page<LocationResponse> getAll(LocationType type, String query, Pageable pageable) {
        boolean hasType = type != null;
        boolean hasQuery = query != null && !query.isBlank();

        Page<Location> page;
        if (hasType && hasQuery) {
            page = locationRepository.searchActiveByType(type, query.trim(), pageable);
        } else if (hasType) {
            page = locationRepository.findAllByTypeAndIsActiveTrue(type, pageable);
        } else if (hasQuery) {
            page = locationRepository.searchActive(query.trim(), pageable);
        } else {
            page = locationRepository.findAllByIsActiveTrue(pageable);
        }

        return page.map(locationMapper::toResponseDto);
    }   

    @Transactional
    public LocationResponse replace(Long id, LocationRequest request) {
        Location location = findActiveLocationOrThrow(id);
        String code = normalizeCode(request.code());

        if (!code.equals(location.getCode())) {
            checkCodeUniquenessForUpdate(code, id);
            location.setCode(code);
        }
        locationMapper.updateEntityFromPut(request, location);

        return saveOrThrowDuplicate(location, code);
    }

    @Transactional
    public LocationResponse patch(Long id, LocationPatchRequest request) {
        Location location = findActiveLocationOrThrow(id);

        if (request.code() != null) {
            String code = normalizeCode(request.code());
            if (!code.equals(location.getCode())) {
                checkCodeUniquenessForUpdate(code, id);
                location.setCode(code);
            }
        }
        locationMapper.updateEntityFromPatch(request, location);

        return saveOrThrowDuplicate(location, location.getCode());
    }

    @Transactional
    public void delete(Long id) {
        Location location = findLocationOrThrow(id);

        if (!location.getIsActive()) {
            throw new BusinessException(LOCATION_ALREADY_DELETED,
                    String.format("Location with id %d is already deleted", id));
        }

        location.setIsActive(false);
        locationRepository.save(location);
    }

    @Transactional
    public LocationResponse activate(Long id) {
        Location location = findLocationOrThrow(id);

        if (location.getIsActive()) {
            throw new BusinessException(LOCATION_ALREADY_ACTIVE,
                    String.format("Location with id %d is already active", id));
        }

        location.setIsActive(true);
        return locationMapper.toResponseDto(locationRepository.save(location));
    }

    private Location findLocationOrThrow(Long id) {
        return locationRepository.findById(id)
                .orElseThrow(() -> new BusinessException(LOCATION_NOT_FOUND,
                        String.format("Location with id %d not found", id)));
    }

    private Location findActiveLocationOrThrow(Long id) {
        Location location = findLocationOrThrow(id);
        if (!location.getIsActive()) {
            throw new BusinessException(LOCATION_ALREADY_DELETED,
                    String.format("Location with id %d is deleted. Use activate to restore it.", id));
        }
        return location;
    }

    private LocationResponse saveOrThrowDuplicate(Location location, String codeForMessage) {
        Location saved;
        try {
            saved = locationRepository.saveAndFlush(location);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(LOCATION_CODE_DUPLICATE,
                    String.format("Location with code '%s' already exists", codeForMessage));
        }
        return locationMapper.toResponseDto(saved);
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(LOCATION_CODE_BLANK);
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private void checkCodeUniqueness(String code) {
        if (locationRepository.existsByCodeIgnoreCase(code)) {
            throw new BusinessException(LOCATION_CODE_DUPLICATE,
                    String.format("Location with code '%s' already exists", code));
        }
    }

    private void checkCodeUniquenessForUpdate(String code, Long id) {
        if (locationRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new BusinessException(LOCATION_CODE_DUPLICATE,
                    String.format("Location with code '%s' already exists", code));
        }
    }
}