package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.entity.Order;
import ru.tsvetikov.warehouse.router.model.repository.OrderRepository;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.ORDER_NOT_FOUND;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderQueryService {
    private final OrderRepository orderRepository;

    @Transactional(readOnly = true)
    public Order getOrderEntityByNumber(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new BusinessException(ORDER_NOT_FOUND,
                        String.format("Order with number '%s' not found", orderNumber)));
    }
}
