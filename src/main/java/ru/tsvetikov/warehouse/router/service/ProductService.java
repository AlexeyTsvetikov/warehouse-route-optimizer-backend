package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.request.ProductPatchRequest;
import ru.tsvetikov.warehouse.router.model.entity.Category;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.repository.ProductRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.ProductRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.ProductResponse;
import ru.tsvetikov.warehouse.router.model.mapper.ProductMapper;

import java.util.Locale;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;


@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final CategoryService categoryService;


    @Transactional(readOnly = true)
    public Product getBySku(String sku) {
        String normalized = normalizeSku(sku);
        return productRepository.findBySkuIgnoreCaseAndIsActiveTrue(normalized)
                .orElseThrow(() -> new BusinessException(PRODUCT_NOT_FOUND,
                        String.format("Product with sku '%s' not found", normalized)));
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        String sku = normalizeSku(request.sku());
        checkSkuUniqueness(sku);

        Category category = findCategoryByNameOrThrow(request.categoryName());

        Product product = productMapper.toEntity(request);
        product.setSku(sku);
        product.setCategory(category);

        return saveOrThrowDuplicate(product, sku);
    }

    @Transactional(readOnly = true)
    public ProductResponse getById(Long id) {
        Product product = productRepository.findByIdAndIsActiveTrue(id)
                .orElseThrow(() -> new BusinessException(PRODUCT_NOT_FOUND,
                        String.format("Product with id %d not found", id)));
        return productMapper.toResponseDto(product);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> getAll(Long categoryId, String query, Pageable pageable) {
        boolean hasCategory = categoryId != null;
        boolean hasQuery = query != null && !query.isBlank();

        Page<Product> page;
        if (hasCategory && hasQuery) {
            page = productRepository.searchActiveByCategoryId(categoryId, query.trim(), pageable);
        } else if (hasCategory) {
            page = productRepository.findByCategoryIdAndIsActiveTrue(categoryId, pageable);
        } else if (hasQuery) {
            page = productRepository.searchActive(query.trim(), pageable);
        } else {
            page = productRepository.findAllByIsActiveTrue(pageable);
        }
        return page.map(productMapper::toResponseDto);
    }

    @Transactional
    public ProductResponse replace(Long id, ProductRequest request) {
        Product product = findActiveProductOrThrow(id);
        String sku = normalizeSku(request.sku());

        if (!sku.equals(product.getSku())) {
            checkSkuUniquenessForUpdate(sku, id);
            product.setSku(sku);
        }
        updateCategoryIfChanged(product, request.categoryName());

        productMapper.updateEntityFromPut(request, product);
        return saveOrThrowDuplicate(product, sku);
    }

    @Transactional
    public ProductResponse patch(Long id, ProductPatchRequest request) {
        Product product = findActiveProductOrThrow(id);

        if (request.sku() != null) {
            String sku = normalizeSku(request.sku());
            if (!sku.equals(product.getSku())) {
                checkSkuUniquenessForUpdate(sku, id);
                product.setSku(sku);
            }
        }
        updateCategoryIfChanged(product, request.categoryName());

        productMapper.updateEntityFromPatch(request, product);
        return saveOrThrowDuplicate(product, product.getSku());
    }

    @Transactional
    public void delete(Long id) {
        Product product = findProductOrThrow(id);

        if (!product.getIsActive()) {
            throw new BusinessException(PRODUCT_ALREADY_DELETED,
                    String.format("Product with id %d is already deleted", id));
        }

        product.setIsActive(false);
        productRepository.save(product);
    }

    @Transactional
    public ProductResponse activate(Long id) {
        Product product = findProductOrThrow(id);

        if (product.getIsActive()) {
            throw new BusinessException(PRODUCT_ALREADY_ACTIVE,
                    String.format("Product with id %d is already active", id));
        }

        product.setIsActive(true);
        return productMapper.toResponseDto(productRepository.save(product));
    }

    private Product findProductOrThrow(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new BusinessException(PRODUCT_NOT_FOUND,
                        String.format("Product with id %d not found", id)));
    }

    private Product findActiveProductOrThrow(Long id) {
        Product product = findProductOrThrow(id);
        if (!product.getIsActive()) {
            throw new BusinessException(PRODUCT_ALREADY_DELETED,
                    String.format("Product with id %d is deleted. Use activate to restore it.", id));
        }
        return product;
    }

    private void updateCategoryIfChanged(Product product, String categoryName) {
        if (categoryName == null) return;

        String normalized = categoryName.trim();
        if (!normalized.equalsIgnoreCase(product.getCategory().getName())) {
            product.setCategory(findCategoryByNameOrThrow(normalized));
        }
    }

    private Category findCategoryByNameOrThrow(String categoryName) {
        return categoryService.getCategoryEntityByCategoryName(categoryName);
    }

    private ProductResponse saveOrThrowDuplicate(Product product, String codeForMessage) {
        Product saved;
        try {
            saved = productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(PRODUCT_SKU_DUPLICATE,
                    String.format("Product with sku '%s' already exists", codeForMessage));
        }
        return productMapper.toResponseDto(saved);
    }

    private String normalizeSku(String sku) {
        if (sku == null || sku.isBlank()) {
            throw new BusinessException(PRODUCT_SKU_BLANK);
        }
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    private void checkSkuUniqueness(String sku) {
        if (productRepository.existsBySkuIgnoreCase(sku)) {
            throw new BusinessException(PRODUCT_SKU_DUPLICATE,
                    String.format("Product with sku '%s' already exists", sku));
        }
    }

    private void checkSkuUniquenessForUpdate(String sku, Long id) {
        if (productRepository.existsBySkuIgnoreCaseAndIdNot(sku, id)) {
            throw new BusinessException(PRODUCT_SKU_DUPLICATE,
                    String.format("Product with sku '%s' already exists", sku));
        }
    }
}