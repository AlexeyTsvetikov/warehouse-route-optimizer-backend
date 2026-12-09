package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.request.WarehouseTaskRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.WarehouseTaskResponse;
import ru.tsvetikov.warehouse.router.model.entity.*;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskStatus;
import ru.tsvetikov.warehouse.router.model.enums.WarehouseTaskType;
import ru.tsvetikov.warehouse.router.model.mapper.WarehouseTaskMapper;
import ru.tsvetikov.warehouse.router.model.repository.WarehouseTaskRepository;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class WarehouseTaskService {
    private final WarehouseTaskRepository warehouseTaskRepository;
    private final WarehouseTaskMapper warehouseTaskMapper;
    private final TaskCompletionService taskCompletionService;
    private final StockService stockService;
    private final ProductService productService;
    private final LocationService locationService;
    private final UserService userService;
    private final OrderQueryService orderQueryService;
    private final OrderItemService orderItemService;

    @Transactional
    public WarehouseTaskResponse create(WarehouseTaskRequest request) {
        ResolvedTaskContext ctx = resolveTaskContext(request);

        WarehouseTask task = new WarehouseTask();
        task.setTaskNumber(generateUniqueTaskNumber());
        task.setType(request.type());
        task.setStatus(WarehouseTaskStatus.CREATED);
        task.setPlannedQuantity(request.plannedQuantity());
        task.setConfirmedQuantity(request.confirmedQuantity());
        task.setProduct(ctx.product());
        task.setSourceLocation(ctx.source());
        task.setTargetLocation(ctx.target());

        if (request.assignedUsername() != null) {
            task.setAssignedUser(userService.getUserEntityByUserName(request.assignedUsername()));
            task.setStatus(WarehouseTaskStatus.ASSIGNED);
        }
        if (request.orderNumber() != null) {
            task.setOrder(orderQueryService.getOrderEntityByNumber(request.orderNumber()));
        }

        if (task.getOrder() != null && task.getType() == WarehouseTaskType.PICKING && !request.skipReserve()) {
            stockService.reserveStockNearest(task.getProduct().getSku(), task.getPlannedQuantity(), 0.0, 0.0);
        }

        return saveOrThrowDuplicate(task);
    }

    @Transactional(readOnly = true)
    public WarehouseTaskResponse getById(Long id) {
        return warehouseTaskMapper.toResponseDto(findTaskOrThrow(id));
    }

    @Transactional(readOnly = true)
    public Page<WarehouseTaskResponse> getAll(String query, WarehouseTaskStatus status, Pageable pageable) {
        boolean hasQuery = query != null && !query.isBlank();
        boolean hasStatus = status != null;

        Page<WarehouseTask> page;
        if (hasQuery && hasStatus) {
            page = warehouseTaskRepository.searchByStatus(status, query.trim(), pageable);
        } else if (hasStatus) {
            page = warehouseTaskRepository.findByStatus(status, pageable);
        } else if (hasQuery) {
            page = warehouseTaskRepository.search(query.trim(), pageable);
        } else {
            page = warehouseTaskRepository.findAll(pageable);
        }
        return page.map(warehouseTaskMapper::toResponseDto);
    }

    @Transactional
    public WarehouseTaskResponse replace(Long id, WarehouseTaskRequest request) {
        WarehouseTask task = findTaskOrThrow(id);
        if (task.getStatus() != WarehouseTaskStatus.CREATED) {
            throw new BusinessException(TASK_CANNOT_BE_MODIFIED, "Cannot replace task in status: " + task.getStatus());
        }

        ResolvedTaskContext ctx = resolveTaskContext(request);

        if (request.plannedQuantity() > 0 && task.getOrder() != null) {
            int remaining = orderItemService.getRemainingQuantity(task.getOrder(), ctx.product());
            if (request.plannedQuantity() > remaining) {
                throw new BusinessException(TASK_INVALID_QUANTITY, "Cannot exceed remaining order quantity: " + remaining);
            }
        }

        task.setType(request.type());
        task.setProduct(ctx.product());
        task.setSourceLocation(ctx.source());
        task.setTargetLocation(ctx.target());
        task.setPlannedQuantity(request.plannedQuantity());

        if (request.assignedUsername() != null) {
            task.setAssignedUser(userService.getUserEntityByUserName(request.assignedUsername()));
            task.setStatus(WarehouseTaskStatus.ASSIGNED);
        }

        task.setUpdatedAt(LocalDateTime.now());
        return warehouseTaskMapper.toResponseDto(warehouseTaskRepository.save(task));
    }

    @Transactional
    public void delete(Long id) {
        WarehouseTask task = findTaskOrThrow(id);
        if (!List.of(WarehouseTaskStatus.CREATED, WarehouseTaskStatus.ASSIGNED, WarehouseTaskStatus.IN_PROGRESS).contains(task.getStatus())) {
            throw new BusinessException(TASK_CANNOT_BE_MODIFIED, "Cannot cancel task in status: " + task.getStatus());
        }
        cancelTaskInternal(task);
    }

    @Transactional
    public WarehouseTaskResponse assignTask(Long id, String username) {
        WarehouseTask task = findTaskOrThrow(id);
        if (task.getStatus() != WarehouseTaskStatus.CREATED) {
            throw new BusinessException(TASK_CANNOT_BE_MODIFIED, "Cannot assign task in status: " + task.getStatus());
        }
        task.setAssignedUser(userService.getUserEntityByUserName(username));
        task.setStatus(WarehouseTaskStatus.ASSIGNED);
        task.setUpdatedAt(LocalDateTime.now());
        return warehouseTaskMapper.toResponseDto(warehouseTaskRepository.save(task));
    }

    @Transactional
    public int takeAllTasks(String username) {
        List<WarehouseTaskResponse> tasks = getAll(null, WarehouseTaskStatus.CREATED, PageRequest.of(0, 500, Sort.by("createdAt"))).getContent();
        int taken = 0;
        for (WarehouseTaskResponse task : tasks) {
            try {
                assignTask(task.id(), username);
                taken++;
            } catch (BusinessException e) {
                log.warn("Could not take task {}: {}", task.id(), e.getMessage());
            }
        }
        return taken;
    }

    @Transactional
    public WarehouseTaskResponse startTask(Long id) {
        WarehouseTask task = findTaskOrThrow(id);
        if (task.getStatus() != WarehouseTaskStatus.ASSIGNED) {
            throw new BusinessException(TASK_CANNOT_BE_MODIFIED, "Cannot start task in status: " + task.getStatus());
        }
        task.setStatus(WarehouseTaskStatus.IN_PROGRESS);
        task.setUpdatedAt(LocalDateTime.now());
        return warehouseTaskMapper.toResponseDto(warehouseTaskRepository.save(task));
    }

    @Transactional
    public WarehouseTaskResponse completeTask(Long id, Integer confirmedQuantity) {
        WarehouseTask task = findTaskOrThrow(id);
        if (task.getStatus() != WarehouseTaskStatus.IN_PROGRESS) {
            throw new BusinessException(TASK_CANNOT_BE_MODIFIED, "Cannot complete task in status: " + task.getStatus());
        }

        int finalQuantity = confirmedQuantity != null ? confirmedQuantity : task.getPlannedQuantity();
        if (finalQuantity < 0) {
            throw new BusinessException(TASK_INVALID_QUANTITY, "Confirmed quantity cannot be negative");
        }

        task.setStatus(WarehouseTaskStatus.COMPLETED);
        task.setConfirmedQuantity(finalQuantity);
        task.setCompletedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());

        WarehouseTask saved = warehouseTaskRepository.save(task);
        taskCompletionService.finalizeTask(saved.getId(), finalQuantity);

        return warehouseTaskMapper.toResponseDto(saved);
    }

    @Transactional
    public void cancelTasksForOrder(String orderNumber) {
        List<WarehouseTask> activeTasks = warehouseTaskRepository.findByOrderOrderNumberAndStatusIn(
                orderNumber, List.of(WarehouseTaskStatus.CREATED, WarehouseTaskStatus.ASSIGNED, WarehouseTaskStatus.IN_PROGRESS));
        for (WarehouseTask task : activeTasks) {
            cancelTaskInternal(task);
        }
    }

    @Transactional(readOnly = true)
    public boolean areAllTasksCompletedForOrder(String orderNumber, WarehouseTaskType taskType) {
        return warehouseTaskRepository.findByOrderNumberAndType(orderNumber, taskType)
                .stream()
                .filter(task -> task.getStatus() != WarehouseTaskStatus.CANCELLED)
                .allMatch(task -> task.getStatus() == WarehouseTaskStatus.COMPLETED);
    }

    @Transactional(readOnly = true)
    public Page<WarehouseTaskResponse> getTasksByUserAndStatus(String username, List<WarehouseTaskStatus> statuses, Pageable pageable) {
        User user = userService.getUserEntityByUserName(username);
        if (statuses == null || statuses.isEmpty()) {
            statuses = Arrays.asList(WarehouseTaskStatus.CREATED, WarehouseTaskStatus.ASSIGNED, WarehouseTaskStatus.IN_PROGRESS, WarehouseTaskStatus.COMPLETED);
        }
        return warehouseTaskRepository.findByAssignedUserIdAndStatusIn(user.getId(), statuses, pageable)
                .map(warehouseTaskMapper::toResponseDto);
    }

    private record ResolvedTaskContext(Product product, Location source, Location target) {
    }

    private ResolvedTaskContext resolveTaskContext(WarehouseTaskRequest request) {
        Product product = productService.getBySku(request.productSku());
        Location source = request.sourceLocationCode() != null
                ? locationService.getByCode(request.sourceLocationCode()) : null;
        Location target = request.targetLocationCode() != null
                ? locationService.getByCode(request.targetLocationCode()) : null;

        validateLocationsForTaskType(request.type(), source, target);

        return new ResolvedTaskContext(product, source, target);
    }

    private void validateLocationsForTaskType(WarehouseTaskType type, Location source, Location target) {
        if (type == WarehouseTaskType.PICKING && source == null)
            throw new BusinessException(TASK_LOCATION_REQUIRED, "Source required for PICKING");
        if (type == WarehouseTaskType.RECEIVING && target == null)
            throw new BusinessException(TASK_LOCATION_REQUIRED, "Target required for RECEIVING");
        if (type == WarehouseTaskType.MOVEMENT && (source == null || target == null))
            throw new BusinessException(TASK_LOCATION_REQUIRED, "Both required for MOVEMENT");
    }

    private WarehouseTask findTaskOrThrow(Long id) {
        return warehouseTaskRepository.findById(id)
                .orElseThrow(() -> new BusinessException(TASK_NOT_FOUND, String.format("Task with id %d not found", id)));
    }

    private WarehouseTaskResponse saveOrThrowDuplicate(WarehouseTask task) {
        try {
            return warehouseTaskMapper.toResponseDto(warehouseTaskRepository.saveAndFlush(task));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(TASK_NUMBER_GENERATION_FAILED);
        }
    }

    private String generateUniqueTaskNumber() {
        long maxId = warehouseTaskRepository.findMaxId().orElse(0L);
        int attempts = 0;
        while (attempts < 3) {
            String candidate = String.format("TASK-%05d", maxId + 1 + attempts);
            if (!warehouseTaskRepository.existsByTaskNumber(candidate)) return candidate;
            attempts++;
        }
        throw new BusinessException(TASK_NUMBER_GENERATION_FAILED);
    }

    private void cancelTaskInternal(WarehouseTask task) {
        stockService.applyTaskCancellation(task);
        task.setStatus(WarehouseTaskStatus.CANCELLED);
        task.setUpdatedAt(LocalDateTime.now());
        warehouseTaskRepository.save(task);
    }
}