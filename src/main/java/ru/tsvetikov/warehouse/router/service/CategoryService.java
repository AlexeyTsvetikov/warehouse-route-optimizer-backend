package ru.tsvetikov.warehouse.router.service;


import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.request.CategoryPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.CategoryRequest;
import ru.tsvetikov.warehouse.router.model.entity.Category;
import ru.tsvetikov.warehouse.router.model.repository.CategoryRepository;
import ru.tsvetikov.warehouse.router.model.dto.response.CategoryResponse;
import ru.tsvetikov.warehouse.router.model.mapper.CategoryMapper;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String name = normalizeName(request.name());
        checkNameUniqueness(name);

        Category category = categoryMapper.toEntity(request);
        category.setName(name);

        return saveOrThrowDuplicate(category, name);
    }

    @Transactional(readOnly = true)
    public CategoryResponse getById(Long id) {
        Category category = categoryRepository.findByIdAndIsActiveTrue(id)
                .orElseThrow(() -> new BusinessException(CATEGORY_NOT_FOUND,
                        String.format("Category with id %d not found", id)));
        return categoryMapper.toResponseDto(category);
    }

    @Transactional(readOnly = true)
    public Page<CategoryResponse> getAll(String query, Pageable pageable) {
        Page<Category> page = (query == null || query.isBlank())
                ? categoryRepository.findAllByIsActiveTrue(pageable)
                : categoryRepository.searchActive(query.trim(), pageable);
        return page.map(categoryMapper::toResponseDto);
    }

    @Transactional(readOnly = true)
    public Category getCategoryEntityByCategoryName(String categoryName) {
        return categoryRepository.findByNameIgnoreCaseAndIsActiveTrue(categoryName)
                .orElseThrow(() -> new BusinessException(CATEGORY_NOT_FOUND,
                        String.format("Category with name '%s' not found", categoryName)));
    }

    @Transactional
    public CategoryResponse replace(Long id, CategoryRequest request) {
        Category category = findActiveCategoryOrThrow(id);
        String name = normalizeName(request.name());

        if (!name.equals(category.getName())) {
            checkNameUniquenessForUpdate(name, id);
            category.setName(name);
        }
        category.setDescription(request.description());

        return saveOrThrowDuplicate(category, name);
    }

    @Transactional
    public CategoryResponse patch(Long id, CategoryPatchRequest request) {
        Category category = findActiveCategoryOrThrow(id);

        if (request.name() != null) {
            String name = normalizeName(request.name());
            if (!name.equals(category.getName())) {
                checkNameUniquenessForUpdate(name, id);
                category.setName(name);
            }
        }
        categoryMapper.updateEntityFromPatch(request, category);

        return saveOrThrowDuplicate(category, category.getName());
    }

    @Transactional
    public void delete(Long id) {
        Category category = findCategoryOrThrow(id);

        if (!category.getIsActive()) {
            throw new BusinessException(CATEGORY_ALREADY_DELETED,
                    String.format("Category with id %d is already deleted", id));
        }

        category.setIsActive(false);
        categoryRepository.save(category);
    }

    @Transactional
    public CategoryResponse activate(Long id) {
        Category category = findCategoryOrThrow(id);

        if (category.getIsActive()) {
            throw new BusinessException(CATEGORY_ALREADY_ACTIVE,
                    String.format("Category with id %d is already active", id));
        }

        category.setIsActive(true);
        return categoryMapper.toResponseDto(categoryRepository.save(category));
    }

    private Category findCategoryOrThrow(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new BusinessException(CATEGORY_NOT_FOUND,
                        String.format("Category with id %d not found", id)));
    }

    private Category findActiveCategoryOrThrow(Long id) {
        Category category = findCategoryOrThrow(id);
        if (!category.getIsActive()) {
            throw new BusinessException(CATEGORY_ALREADY_DELETED,
                    String.format("Category with id %d is deleted. Use activate to restore it.", id));
        }
        return category;
    }

    private CategoryResponse saveOrThrowDuplicate(Category category, String nameForMessage) {
        Category saved;
        try {
            saved = categoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(CATEGORY_NAME_DUPLICATE,
                    String.format("Category with name '%s' already exists", nameForMessage));
        }
        return categoryMapper.toResponseDto(saved);
    }

    private String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(CATEGORY_NAME_BLANK);
        }
        return name.trim();
    }

    private void checkNameUniqueness(String name) {
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new BusinessException(CATEGORY_NAME_DUPLICATE,
                    String.format("Category with name '%s' already exists", name));
        }
    }

    private void checkNameUniquenessForUpdate(String name, Long id) {
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new BusinessException(CATEGORY_NAME_DUPLICATE,
                    String.format("Category with name '%s' already exists", name));
        }
    }
}