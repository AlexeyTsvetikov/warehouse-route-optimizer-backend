package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.dto.response.RouteResponse;
import ru.tsvetikov.warehouse.router.model.dto.response.WarehouseTaskResponse;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoutingService {

    private final LocationService locationService;

    public RouteResponse calculateCombinedRoute(List<WarehouseTaskResponse> allTasks, double startX, double startY) {
        if (allTasks.isEmpty()) {
            return new RouteResponse(List.of(), List.of(), 0.0, 0.0);
        }

        Set<String> codes = allTasks.stream()
                .map(this::getLocationCode)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, Location> locationsMap = locationService.getLocationsByCodes(codes);

        double fifoDistance = calculateTotalDistance(allTasks, startX, startY, locationsMap);

        List<WarehouseTaskResponse> remaining = new ArrayList<>(allTasks);
        List<WarehouseTaskResponse> tspOrder = new ArrayList<>();
        double currentX = startX, currentY = startY;

        while (!remaining.isEmpty()) {
            WarehouseTaskResponse nearest = null;
            double minDistance = Double.MAX_VALUE;

            for (WarehouseTaskResponse candidate : remaining) {
                double dist = distanceFromPoint(candidate, currentX, currentY, locationsMap);
                if (dist < minDistance || nearest == null) {
                    minDistance = dist;
                    nearest = candidate;
                }
            }

            tspOrder.add(nearest);
            remaining.remove(nearest);

            Location loc = getLocation(nearest, locationsMap);
            if (loc != null) {
                currentX = loc.getCoordX();
                currentY = loc.getCoordY();
            }
        }

        double tspDistance = calculateTotalDistance(tspOrder, startX, startY, locationsMap);

        double roundedFifo = Math.round(fifoDistance * 100.0) / 100.0;
        double roundedTsp = Math.round(tspDistance * 100.0) / 100.0;

        log.info("Combined route: FIFO={}m, TSP={}m, Saved={}m ({}%)",
                roundedFifo, roundedTsp,
                Math.round((roundedFifo - roundedTsp) * 100.0) / 100.0,
                roundedFifo > 0 ? (int) Math.round((1 - roundedTsp / roundedFifo) * 100) : 0);

        return new RouteResponse(allTasks, tspOrder, fifoDistance, tspDistance);
    }

    private double distanceFromPoint(WarehouseTaskResponse task, double x, double y, Map<String, Location> locationsMap) {
        Location loc = getLocation(task, locationsMap);
        if (loc == null) return Double.MAX_VALUE;
        return calculateManhattanDistance(x, y, loc.getCoordX(), loc.getCoordY());
    }

    private double calculateTotalDistance(List<WarehouseTaskResponse> tasks, double startX, double startY, Map<String, Location> locationsMap) {
        double total = 0;
        double prevX = startX, prevY = startY;

        for (WarehouseTaskResponse task : tasks) {
            Location loc = getLocation(task, locationsMap);
            if (loc != null) {
                total += calculateManhattanDistance(prevX, prevY, loc.getCoordX(), loc.getCoordY());
                prevX = loc.getCoordX();
                prevY = loc.getCoordY();
            }
        }

        return total;
    }

    private double calculateManhattanDistance(double x1, double y1, double x2, double y2) {
        return Math.abs(x1 - x2) + Math.abs(y1 - y2);
    }

    private Location getLocation(WarehouseTaskResponse task, Map<String, Location> locationsMap) {
        String code = getLocationCode(task);
        return code != null ? locationsMap.get(code.toUpperCase(Locale.ROOT)) : null;
    }

    private String getLocationCode(WarehouseTaskResponse task) {
        if (task.sourceLocationCode() != null) return task.sourceLocationCode();
        if (task.targetLocationCode() != null) return task.targetLocationCode();
        return null;
    }
}