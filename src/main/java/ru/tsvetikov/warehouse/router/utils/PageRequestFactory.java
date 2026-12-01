package ru.tsvetikov.warehouse.router.utils;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.exception.ErrorCode;

import java.util.Set;

public final class PageRequestFactory {

    private static final int DEFAULT_PAGE = 1;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private PageRequestFactory() {
    }

    public static PageRequest create(
            Integer page,
            Integer perPage,
            String sortBy,
            Sort.Direction order,
            Set<String> allowedSortFields,
            String defaultSortField
    ) {
        if (allowedSortFields == null || allowedSortFields.isEmpty()) {
            throw new IllegalStateException("allowedSortedFields must not be empty");
        }
        if (defaultSortField == null || !allowedSortFields.contains(defaultSortField)) {
            throw new IllegalStateException(
                    "defaultSortField '" + defaultSortField + "' not in " + allowedSortFields);
        }

        int pageNumber = (page == null || page < 1) ? DEFAULT_PAGE : page;
        int pageSize = (perPage == null || perPage < 1) ? DEFAULT_PAGE_SIZE : Math.min(perPage, MAX_PAGE_SIZE);

        String sortField = (sortBy == null || sortBy.isBlank()) ? defaultSortField : sortBy;
        if (!allowedSortFields.contains(sortField)) {
            throw new BusinessException(ErrorCode.INVALID_SORT_FIELD,
                    String.format("Sort field '%s' not allowed. Allowed: %s", sortField, allowedSortFields));
        }

        Sort.Direction direction = (order == null) ? Sort.Direction.ASC : order;

        return PageRequest.of(pageNumber - 1, pageSize, Sort.by(direction, sortField));
    }
}
