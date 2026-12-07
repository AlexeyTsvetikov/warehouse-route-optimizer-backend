package ru.tsvetikov.warehouse.router.service;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.request.ProductPatchRequest;
import ru.tsvetikov.warehouse.router.model.entity.Category;
import ru.tsvetikov.warehouse.router.model.entity.Product;
import ru.tsvetikov.warehouse.router.model.repository.ProductRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.ProductRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.ProductResponse;
import ru.tsvetikov.warehouse.router.model.mapper.ProductMapper;
import ru.tsvetikov.warehouse.router.testdata.ProductTestData;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    ProductRepository productRepository;
    @Mock
    ProductMapper productMapper;
    @Mock
    CategoryService categoryService;
    @InjectMocks
    ProductService productService;

    private final Category defaultCategory = Category.builder().name("Двигатель и топливная система").build();

    @Nested
    class GetBySku {

        @Test
        void shouldReturnProduct() {
            String sku = "BRP-ENG-001";
            Product entity = ProductTestData.entityBuilder().build();

            when(productRepository.findBySkuIgnoreCaseAndIsActiveTrue(sku)).thenReturn(Optional.of(entity));

            Product result = productService.getBySku(sku);

            assertThat(result).isEqualTo(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(productRepository.findBySkuIgnoreCaseAndIsActiveTrue("BRP-ENG-002")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.getBySku("BRP-ENG-002"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_NOT_FOUND);
        }

        @ParameterizedTest(name = "[{index}] sku = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenSkuIsNullOrBlank(String sku) {
            assertThatThrownBy(() -> productService.getBySku(sku))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_BLANK);

            verifyNoInteractions(productRepository);
        }

        @Test
        void shouldNormalizeSkuBeforeSearch() {
            Product entity = ProductTestData.entityBuilder().build();
            when(productRepository.findBySkuIgnoreCaseAndIsActiveTrue("BRP-ENG-001")).thenReturn(Optional.of(entity));

            Product result = productService.getBySku("  brp-eng-001  ");

            assertThat(result).isEqualTo(entity);
        }
    }

    @Nested
    class Create {

        @Test
        void shouldCreateProduct() {
            ProductRequest request = ProductTestData.request("  brp-eng-001  ");
            Product product = ProductTestData.entityBuilder().sku(null).category(null).build();
            ProductResponse response = ProductTestData.response();

            when(productRepository.existsBySkuIgnoreCase("BRP-ENG-001")).thenReturn(false);
            when(categoryService.getCategoryEntityByCategoryName(request.categoryName())).thenReturn(defaultCategory);
            when(productMapper.toEntity(request)).thenReturn(product);
            when(productRepository.saveAndFlush(product)).thenReturn(product);
            when(productMapper.toResponseDto(product)).thenReturn(response);

            ProductResponse result = productService.create(request);

            assertThat(result).isEqualTo(response);
            assertThat(product.getSku()).isEqualTo("BRP-ENG-001");
            assertThat(product.getCategory()).isEqualTo(defaultCategory);
        }

        @Test
        void shouldThrowWhenSkuExists() {
            ProductRequest request = ProductTestData.request();
            when(productRepository.existsBySkuIgnoreCase("BRP-ENG-001")).thenReturn(true);

            assertThatThrownBy(() -> productService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_DUPLICATE);

            verifyNoInteractions(productMapper);
            verifyNoInteractions(categoryService);
            verify(productRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            ProductRequest request = ProductTestData.request();
            Product product = ProductTestData.entityBuilder().build();

            when(productRepository.existsBySkuIgnoreCase("BRP-ENG-001")).thenReturn(false);
            when(categoryService.getCategoryEntityByCategoryName(request.categoryName())).thenReturn(defaultCategory);
            when(productMapper.toEntity(request)).thenReturn(product);
            when(productRepository.saveAndFlush(product)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> productService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_DUPLICATE);
        }

        @ParameterizedTest(name = "[{index}] sku = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenSkuIsNullOrBlank(String sku) {
            ProductRequest request = ProductTestData.request(sku);

            assertThatThrownBy(() -> productService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_BLANK);

            verifyNoInteractions(productMapper);
            verifyNoInteractions(categoryService);
            verify(productRepository, never()).saveAndFlush(any());
        }


    }

    @Nested
    class GetById {

        @Test
        void shouldReturnProduct() {
            Product entity = ProductTestData.entityBuilder().id(1L).build();
            ProductResponse response = ProductTestData.response();

            when(productRepository.findByIdAndIsActiveTrue(1L)).thenReturn(Optional.of(entity));
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(productService.getById(1L)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(productRepository.findByIdAndIsActiveTrue(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.getById(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_NOT_FOUND);

            verifyNoInteractions(productMapper);
        }
    }

    @Nested
    class GetAll {

        private final Pageable pageable = PageRequest.of(0, 10);
        private final Product entity = ProductTestData.entityBuilder().id(1L).build();
        private final ProductResponse response = ProductTestData.response();
        private final Page<Product> page = new PageImpl<>(List.of(entity), pageable, 1);

        @Test
        void shouldReturnAllActiveWhenNoFilters() {
            when(productRepository.findAllByIsActiveTrue(pageable)).thenReturn(page);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            Page<ProductResponse> result = productService.getAll(null, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(productRepository).findAllByIsActiveTrue(pageable);
        }

        @Test
        void shouldSearchWhenOnlyQueryProvided() {
            when(productRepository.searchActive("brp", pageable)).thenReturn(page);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            Page<ProductResponse> result = productService.getAll(null, "  brp  ", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(productRepository).searchActive("brp", pageable);
        }

        @Test
        void shouldFilterByCategoryWhenOnlyCategoryProvided() {
            when(productRepository.findByCategoryIdAndIsActiveTrue(5L, pageable)).thenReturn(page);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            Page<ProductResponse> result = productService.getAll(5L, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(productRepository).findByCategoryIdAndIsActiveTrue(5L, pageable);
        }

        @Test
        void shouldSearchWithinCategoryWhenBothProvided() {
            when(productRepository.searchActiveByCategoryId(5L, "brp", pageable)).thenReturn(page);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            Page<ProductResponse> result = productService.getAll(5L, "  brp  ", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(productRepository).searchActiveByCategoryId(5L, "brp", pageable);
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldReturnByCategoryWhenQueryIsBlank(String query) {
            when(productRepository.findByCategoryIdAndIsActiveTrue(5L, pageable)).thenReturn(page);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            Page<ProductResponse> result = productService.getAll(5L, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(productRepository).findByCategoryIdAndIsActiveTrue(5L, pageable);
            verify(productRepository, never()).searchActiveByCategoryId(anyLong(), anyString(), any());
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldReturnAllActiveWhenCategoryIsNullAndQueryIsBlank(String query) {
            when(productRepository.findAllByIsActiveTrue(pageable)).thenReturn(page);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            Page<ProductResponse> result = productService.getAll(null, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(productRepository).findAllByIsActiveTrue(pageable);
            verify(productRepository, never()).searchActive(anyString(), any());
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldReplaceAllFields() {

            ProductRequest request = ProductTestData.request("BRP-ENG-002", "Новая категория");
            Product entity = ProductTestData.entityBuilder().id(1L).build();
            ProductResponse response = ProductTestData.response();
            Category newCategory = Category.builder().name("Новая категория").build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.existsBySkuIgnoreCaseAndIdNot("BRP-ENG-002", 1L)).thenReturn(false);
            when(categoryService.getCategoryEntityByCategoryName("Новая категория")).thenReturn(newCategory);
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            ProductResponse result = productService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getSku()).isEqualTo("BRP-ENG-002");
            assertThat(entity.getCategory()).isEqualTo(newCategory);
            verify(productMapper).updateEntityFromPut(request, entity);
        }


        @Test
        void shouldThrowWhenUpdatedSkuExists() {
            ProductRequest request = ProductTestData.request("BRP-ENG-002");
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.existsBySkuIgnoreCaseAndIdNot("BRP-ENG-002", 1L)).thenReturn(true);

            assertThatThrownBy(() -> productService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_DUPLICATE);

            verify(productRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenCategoryNotFound() {

            ProductRequest request = ProductTestData.request("BRP-ENG-001", "Несуществующая категория");
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryService.getCategoryEntityByCategoryName("Несуществующая категория"))
                    .thenThrow(new BusinessException(CATEGORY_NOT_FOUND));

            assertThatThrownBy(() -> productService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);

            verify(productRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenReplacingDeletedProduct() {
            ProductRequest request = ProductTestData.request();
            Product entity = ProductTestData.entityBuilder().id(1L).isActive(false).build(); // Удалённый

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> productService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_ALREADY_DELETED);

            verifyNoInteractions(productMapper);
            verify(productRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldNotCheckUniquenessOrFetchCategoryWhenUnchanged() {
            ProductRequest request = ProductTestData.request("  brp-eng-001  ");
            Product entity = ProductTestData.entityBuilder().id(1L).build();
            ProductResponse response = ProductTestData.response();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            ProductResponse result = productService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            verify(productRepository, never()).existsBySkuIgnoreCaseAndIdNot(anyString(), anyLong());
            verifyNoInteractions(categoryService);
            verify(productMapper).updateEntityFromPut(request, entity);
        }

        @Test
        void shouldThrowWhenProductNotFound() {
            ProductRequest request = ProductTestData.request();
            when(productRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.replace(99L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_NOT_FOUND);

            verifyNoInteractions(productMapper, categoryService);
        }

        @Test
        void shouldNotQueryCategoryWhenNameIsSameIgnoringCaseAndSpaces() {
            ProductRequest request = ProductTestData.request("BRP-ENG-001", "  двигатель И топливная система  ");
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(ProductTestData.response());

            productService.replace(1L, request);

            verifyNoInteractions(categoryService);
            assertThat(entity.getCategory().getName()).isEqualTo("Двигатель и топливная система");
        }
    }

    @Nested
    class Patch {

        @Test
        void shouldPatchOnlyName() {
            ProductPatchRequest request = ProductTestData.patchName("Новое имя");
            Product entity = ProductTestData.entityBuilder().id(1L).build();
            ProductResponse response = ProductTestData.response();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            productService.patch(1L, request);

            verify(productMapper).updateEntityFromPatch(request, entity);
            verifyNoInteractions(categoryService);
            verify(productRepository, never()).existsBySkuIgnoreCaseAndIdNot(anyString(), anyLong());
        }

        @Test
        void shouldPatchSkuAndCategory() {
            ProductPatchRequest request = ProductTestData.patchSkuAndCategory("BRP-ENG-002", "Новая категория");
            Product entity = ProductTestData.entityBuilder().id(1L).build();
            Category newCategory = Category.builder().name("Новая категория").build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.existsBySkuIgnoreCaseAndIdNot("BRP-ENG-002", 1L)).thenReturn(false);
            when(categoryService.getCategoryEntityByCategoryName("Новая категория")).thenReturn(newCategory);
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(ProductTestData.response());

            productService.patch(1L, request);

            assertThat(entity.getSku()).isEqualTo("BRP-ENG-002");
            assertThat(entity.getCategory()).isEqualTo(newCategory);
            verify(productMapper).updateEntityFromPatch(request, entity);
        }

        @Test
        void shouldPatchSkuWhenChanged() {
            ProductPatchRequest request = ProductTestData.patchSku("BRP-ENG-002");
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.existsBySkuIgnoreCaseAndIdNot("BRP-ENG-002", 1L)).thenReturn(false);
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(ProductTestData.response());

            productService.patch(1L, request);

            assertThat(entity.getSku()).isEqualTo("BRP-ENG-002");
            verify(productRepository).existsBySkuIgnoreCaseAndIdNot("BRP-ENG-002", 1L);
        }

        @Test
        void shouldNotQueryCategoryWhenNameIsSameIgnoringCaseAndSpaces() {
            ProductPatchRequest request = ProductTestData.patchCategory("  двигатель И топливная система  ");
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(ProductTestData.response());

            productService.patch(1L, request);

            verifyNoInteractions(categoryService);
            assertThat(entity.getCategory().getName()).isEqualTo("Двигатель и топливная система");
        }

        @Test
        void shouldNotCheckUniquenessAndNotSetSkuWhenSkuIsSame() {
            ProductPatchRequest request = ProductTestData.patchSku("  brp-eng-001  ");

            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.saveAndFlush(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(ProductTestData.response());

            productService.patch(1L, request);

            verify(productRepository, never()).existsBySkuIgnoreCaseAndIdNot(anyString(), anyLong());

            assertThat(entity.getSku()).isEqualTo("BRP-ENG-001");
        }

        @ParameterizedTest(name = "[{index}] sku = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldThrowWhenPatchedSkuIsBlank(String blankSku) {
            ProductPatchRequest request = ProductTestData.patchSku(blankSku);
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> productService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_BLANK);

            verify(productRepository, never()).saveAndFlush(any());
            verifyNoInteractions(productMapper);
        }

        @Test
        void shouldThrowWhenPatchedSkuAlreadyExists() {
            ProductPatchRequest request = ProductTestData.patchSku("BRP-ENG-002");
            Product entity = ProductTestData.entityBuilder().id(1L).build();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.existsBySkuIgnoreCaseAndIdNot("BRP-ENG-002", 1L)).thenReturn(true);

            assertThatThrownBy(() -> productService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_SKU_DUPLICATE);

            verify(productRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Delete {

        @Test
        void shouldSoftDelete() {
            Product entity = ProductTestData.entityBuilder().id(1L).build();
            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.save(entity)).thenReturn(entity);

            productService.delete(1L);

            assertThat(entity.getIsActive()).isFalse();
            verify(productRepository).save(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(productRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.delete(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_NOT_FOUND);

            verify(productRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenAlreadyDeleted() {
            Product entity = ProductTestData.entityBuilder().id(1L).isActive(false).build();
            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> productService.delete(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_ALREADY_DELETED);

            verify(productRepository, never()).save(any());
        }
    }

    @Nested
    class Activate {

        @Test
        void shouldRestoreDeleted() {
            Product entity = ProductTestData.entityBuilder().id(1L).isActive(false).build();
            ProductResponse response = ProductTestData.response();

            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(productRepository.save(entity)).thenReturn(entity);
            when(productMapper.toResponseDto(entity)).thenReturn(response);

            ProductResponse result = productService.activate(1L);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getIsActive()).isTrue();
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(productRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> productService.activate(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_NOT_FOUND);

            verify(productRepository, never()).save(any());
            verifyNoInteractions(productMapper);
        }

        @Test
        void shouldThrowWhenAlreadyActive() {
            Product entity = ProductTestData.entityBuilder().id(1L).isActive(true).build();
            when(productRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> productService.activate(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(PRODUCT_ALREADY_ACTIVE);

            verify(productRepository, never()).save(any());
            verifyNoInteractions(productMapper);
        }
    }
}