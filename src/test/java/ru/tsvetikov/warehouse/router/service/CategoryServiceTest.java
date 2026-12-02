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
import ru.tsvetikov.warehouse.router.model.dto.request.CategoryPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.CategoryRequest;
import ru.tsvetikov.warehouse.router.model.entity.Category;
import ru.tsvetikov.warehouse.router.model.repository.CategoryRepository;
import ru.tsvetikov.warehouse.router.model.dto.response.CategoryResponse;
import ru.tsvetikov.warehouse.router.model.mapper.CategoryMapper;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    CategoryRepository categoryRepository;

    @Mock
    CategoryMapper categoryMapper;

    @InjectMocks
    CategoryService categoryService;

    @Nested
    class Create {

        @Test
        void shouldCreateCategory() {
            CategoryRequest request = new CategoryRequest("Electronics", "Description");
            Category entity = Category.builder().build();
            Category saved = Category.builder().id(1L).name("Electronics").description("Description").build();
            CategoryResponse response = new CategoryResponse(1L, "Electronics", "Description");

            when(categoryRepository.existsByNameIgnoreCase("Electronics")).thenReturn(false);
            when(categoryMapper.toEntity(request)).thenReturn(entity);
            when(categoryRepository.saveAndFlush(entity)).thenReturn(saved);
            when(categoryMapper.toResponseDto(saved)).thenReturn(response);

            assertThat(categoryService.create(request)).isEqualTo(response);
        }

        @Test
        void shouldTrimNameBeforeSave() {
            CategoryRequest request = new CategoryRequest("  Electronics  ", "Description");
            Category entity = Category.builder().build();
            Category saved = Category.builder().id(1L).name("Electronics").build();

            when(categoryRepository.existsByNameIgnoreCase("Electronics")).thenReturn(false);
            when(categoryMapper.toEntity(request)).thenReturn(entity);
            when(categoryRepository.saveAndFlush(any(Category.class))).thenReturn(saved);
            when(categoryMapper.toResponseDto(saved)).thenReturn(new CategoryResponse(1L, "Electronics", null));

            categoryService.create(request);

            verify(categoryRepository).existsByNameIgnoreCase("Electronics");
            verify(categoryRepository).saveAndFlush(argThat(c -> "Electronics".equals(c.getName())));
        }

        @Test
        void shouldThrowWhenNameExists() {
            CategoryRequest request = new CategoryRequest("Electronics", "Description");
            when(categoryRepository.existsByNameIgnoreCase("Electronics")).thenReturn(true);

            assertThatThrownBy(() -> categoryService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_DUPLICATE);

            verifyNoInteractions(categoryMapper);
            verify(categoryRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            CategoryRequest request = new CategoryRequest("Electronics", "Description");
            Category entity = Category.builder().build();

            when(categoryRepository.existsByNameIgnoreCase("Electronics")).thenReturn(false);
            when(categoryMapper.toEntity(request)).thenReturn(entity);
            when(categoryRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> categoryService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_DUPLICATE);
        }

        @ParameterizedTest(name = "[{index}] name = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenNameIsNullOrBlank(String name) {
            CategoryRequest request = new CategoryRequest(name, "Description");

            assertThatThrownBy(() -> categoryService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_BLANK);

            verifyNoInteractions(categoryMapper);
            verify(categoryRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class GetById {

        @Test
        void shouldReturnCategory() {
            Category entity = activeCategory(1L, "Electronics", "Description");
            CategoryResponse response = new CategoryResponse(1L, "Electronics", "Description");

            when(categoryRepository.findByIdAndIsActiveTrue(1L)).thenReturn(Optional.of(entity));
            when(categoryMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(categoryService.getById(1L)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(categoryRepository.findByIdAndIsActiveTrue(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.getById(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);

            verify(categoryMapper, never()).toResponseDto(any());
        }
    }

    @Nested
    class GetAll {

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldReturnAllActiveWhenQueryIsNullOrBlank(String query) {
            Pageable pageable = PageRequest.of(0, 10);
            Category entity = activeCategory(1L, "Electronics", "Description");
            CategoryResponse response = new CategoryResponse(1L, "Electronics", "Description");
            Page<Category> page = new PageImpl<>(List.of(entity), pageable, 1);

            when(categoryRepository.findAllByIsActiveTrue(pageable)).thenReturn(page);
            when(categoryMapper.toResponseDto(entity)).thenReturn(response);

            Page<CategoryResponse> result = categoryService.getAll(query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            assertThat(result.getTotalElements()).isEqualTo(1);
            verify(categoryRepository).findAllByIsActiveTrue(pageable);
            verify(categoryRepository, never()).searchActive(anyString(), any(Pageable.class));
        }

        @Test
        void shouldSearchWhenQueryIsProvided() {
            Pageable pageable = PageRequest.of(0, 10);
            Category entity = activeCategory(1L, "Electronics", "Description");
            CategoryResponse response = new CategoryResponse(1L, "Electronics", "Description");
            Page<Category> page = new PageImpl<>(List.of(entity), pageable, 1);

            when(categoryRepository.searchActive("Elect", pageable)).thenReturn(page);
            when(categoryMapper.toResponseDto(entity)).thenReturn(response);

            Page<CategoryResponse> result = categoryService.getAll("  Elect  ", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(categoryRepository).searchActive("Elect", pageable);
            verify(categoryRepository, never()).findAllByIsActiveTrue(any(Pageable.class));
        }
    }

    @Nested
    class GetEntityByName {

        @Test
        void shouldReturnCategory() {
            Category entity = activeCategory(1L, "Electronics", "Description");
            when(categoryRepository.findByNameIgnoreCaseAndIsActiveTrue("Electronics"))
                    .thenReturn(Optional.of(entity));

            assertThat(categoryService.getCategoryEntityByCategoryName("Electronics")).isEqualTo(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(categoryRepository.findByNameIgnoreCaseAndIsActiveTrue("Unknown"))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.getCategoryEntityByCategoryName("Unknown"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldUpdateNameAndDescription() {
            Category entity = activeCategory(1L, "Electronics", "Old Description");
            Category saved = activeCategory(1L, "Products", "New Description");
            CategoryResponse response = new CategoryResponse(1L, "Products", "New Description");

            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Products", 1L)).thenReturn(false);
            when(categoryRepository.saveAndFlush(entity)).thenReturn(saved);
            when(categoryMapper.toResponseDto(saved)).thenReturn(response);

            assertThat(categoryService.replace(1L, new CategoryRequest("Products", "New Description")))
                    .isEqualTo(response);
            assertThat(entity.getName()).isEqualTo("Products");
            assertThat(entity.getDescription()).isEqualTo("New Description");
        }

        @Test
        void shouldNotCheckUniquenessWhenNameUnchanged() {
            Category entity = activeCategory(1L, "Electronics", "Old");
            Category saved = activeCategory(1L, "Electronics", "New");

            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.saveAndFlush(entity)).thenReturn(saved);
            when(categoryMapper.toResponseDto(saved))
                    .thenReturn(new CategoryResponse(1L, "Electronics", "New"));

            categoryService.replace(1L, new CategoryRequest("Electronics", "New"));

            verify(categoryRepository, never()).existsByNameIgnoreCaseAndIdNot(anyString(), anyLong());
        }

        @Test
        void shouldThrowWhenNameExists() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Products", 1L)).thenReturn(true);

            assertThatThrownBy(() -> categoryService.replace(1L, new CategoryRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_DUPLICATE);

            verify(categoryRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenNameIsNull() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> categoryService.replace(1L, new CategoryRequest(null, "Description")))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_BLANK);

            verify(categoryRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenCategoryIsDeleted() {
            Category entity = deletedCategory(1L, "Electronics");
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> categoryService.replace(1L, new CategoryRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_ALREADY_DELETED);

            verify(categoryRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Products", 1L)).thenReturn(false);
            when(categoryRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> categoryService.replace(1L, new CategoryRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_DUPLICATE);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.replace(99L, new CategoryRequest("Products", "Desc")))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);

            verify(categoryRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Patch {

        @Test
        void shouldPatchOnlyDescription() {
            Category entity = activeCategory(1L, "Electronics", "Old");
            Category saved = activeCategory(1L, "Electronics", "New");

            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.saveAndFlush(entity)).thenReturn(saved);
            when(categoryMapper.toResponseDto(saved))
                    .thenReturn(new CategoryResponse(1L, "Electronics", "New"));

            categoryService.patch(1L, new CategoryPatchRequest(null, "New"));

            verify(categoryRepository, never()).existsByNameIgnoreCaseAndIdNot(anyString(), anyLong());
            verify(categoryMapper).updateEntityFromPatch(any(), eq(entity));
        }

        @Test
        void shouldPatchOnlyName() {
            Category entity = activeCategory(1L, "Electronics", "Desc");
            Category saved = activeCategory(1L, "Products", "Desc");

            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Products", 1L)).thenReturn(false);
            when(categoryRepository.saveAndFlush(entity)).thenReturn(saved);
            when(categoryMapper.toResponseDto(saved))
                    .thenReturn(new CategoryResponse(1L, "Products", "Desc"));

            categoryService.patch(1L, new CategoryPatchRequest("Products", null));

            assertThat(entity.getName()).isEqualTo("Products");
            verify(categoryRepository).existsByNameIgnoreCaseAndIdNot("Products", 1L);
        }

        @Test
        void shouldNotCheckUniquenessWhenNameUnchanged() {
            Category entity = activeCategory(1L, "Electronics", null);

            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.saveAndFlush(entity)).thenReturn(entity);
            when(categoryMapper.toResponseDto(entity))
                    .thenReturn(new CategoryResponse(1L, "Electronics", null));

            categoryService.patch(1L, new CategoryPatchRequest("Electronics", null));

            verify(categoryRepository, never()).existsByNameIgnoreCaseAndIdNot(anyString(), anyLong());
        }

        @Test
        void shouldThrowWhenNameExists() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Products", 1L)).thenReturn(true);

            assertThatThrownBy(() -> categoryService.patch(1L, new CategoryPatchRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_DUPLICATE);

            verify(categoryRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenCategoryIsDeleted() {
            Category entity = deletedCategory(1L, "Electronics");
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> categoryService.patch(1L, new CategoryPatchRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_ALREADY_DELETED);

            verify(categoryRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Products", 1L)).thenReturn(false);
            when(categoryRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> categoryService.patch(1L, new CategoryPatchRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NAME_DUPLICATE);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.patch(99L, new CategoryPatchRequest("Products", null)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);

            verify(categoryRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Delete {

        @Test
        void shouldSoftDelete() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));

            categoryService.delete(1L);

            assertThat(entity.getIsActive()).isFalse();
            verify(categoryRepository).save(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.delete(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);
        }

        @Test
        void shouldThrowWhenAlreadyDeleted() {
            Category entity = deletedCategory(1L, "Electronics");
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> categoryService.delete(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_ALREADY_DELETED);

            verify(categoryRepository, never()).save(any());
        }
    }

    @Nested
    class Activate {

        @Test
        void shouldRestoreDeleted() {
            Category entity = deletedCategory(1L, "Electronics");
            CategoryResponse response = new CategoryResponse(1L, "Electronics", null);

            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(categoryRepository.save(entity)).thenReturn(entity);
            when(categoryMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(categoryService.activate(1L)).isEqualTo(response);
            assertThat(entity.getIsActive()).isTrue();
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.activate(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_NOT_FOUND);
        }

        @Test
        void shouldThrowWhenAlreadyActive() {
            Category entity = activeCategory(1L, "Electronics", null);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> categoryService.activate(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(CATEGORY_ALREADY_ACTIVE);

            verify(categoryRepository, never()).save(any());
        }
    }

    @SuppressWarnings("SameParameterValue")
    private Category activeCategory(Long id, String name, String description) {
        return Category.builder().id(id).name(name).description(description).isActive(true).build();
    }

    @SuppressWarnings("SameParameterValue")
    private Category deletedCategory(Long id, String name) {
        return Category.builder().id(id).name(name).isActive(false).build();
    }
}