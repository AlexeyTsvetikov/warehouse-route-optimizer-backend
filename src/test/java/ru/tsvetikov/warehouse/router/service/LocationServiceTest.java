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
import ru.tsvetikov.warehouse.router.model.dto.request.LocationPatchRequest;
import ru.tsvetikov.warehouse.router.model.entity.Location;
import ru.tsvetikov.warehouse.router.model.repository.LocationRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.LocationRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.LocationResponse;
import ru.tsvetikov.warehouse.router.model.enums.LocationType;
import ru.tsvetikov.warehouse.router.model.mapper.LocationMapper;
import ru.tsvetikov.warehouse.router.testdata.LocationTestData;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class LocationServiceTest {

    @Mock
    LocationRepository locationRepository;

    @Mock
    LocationMapper locationMapper;

    @InjectMocks
    LocationService locationService;

    @Nested
    class Create {

        @Test
        void shouldCreateLocation() {
            LocationRequest request = LocationTestData.request("  recv-01  ");
            Location entity = LocationTestData.entityBuilder().build();
            Location saved = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();
            LocationResponse response = LocationTestData.response();

            when(locationRepository.existsByCodeIgnoreCase("RECV-01")).thenReturn(false);
            when(locationMapper.toEntity(request)).thenReturn(entity);
            when(locationRepository.saveAndFlush(entity)).thenReturn(saved);
            when(locationMapper.toResponseDto(saved)).thenReturn(response);

            LocationResponse result = locationService.create(request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getCode()).isEqualTo("RECV-01");
            verify(locationRepository).saveAndFlush(entity);
        }

        @Test
        void shouldThrowWhenCodeExists() {
            LocationRequest request = LocationTestData.request("recv-01");
            when(locationRepository.existsByCodeIgnoreCase("RECV-01")).thenReturn(true);

            assertThatThrownBy(() -> locationService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_DUPLICATE);

            verifyNoInteractions(locationMapper);
            verify(locationRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            LocationRequest request = LocationTestData.request("recv-01");
            Location entity = LocationTestData.entityBuilder().build();

            when(locationRepository.existsByCodeIgnoreCase("RECV-01")).thenReturn(false);
            when(locationMapper.toEntity(request)).thenReturn(entity);
            when(locationRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> locationService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_DUPLICATE);
        }

        @ParameterizedTest(name = "[{index}] code = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenCodeIsNullOrBlank(String code) {
            LocationRequest request = LocationTestData.request(code);

            assertThatThrownBy(() -> locationService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_BLANK);

            verifyNoInteractions(locationMapper);
            verify(locationRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class GetByCode {

        @Test
        void shouldReturnLocation() {
            Location entity = LocationTestData.entityBuilder().code("RECV-01").build();
            when(locationRepository.findByCodeIgnoreCaseAndIsActiveTrue("RECV-01")).thenReturn(Optional.of(entity));

            Location result = locationService.getByCode("recv-01");

            assertThat(result).isEqualTo(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(locationRepository.findByCodeIgnoreCaseAndIsActiveTrue("RECV-01")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> locationService.getByCode("recv-01"))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_NOT_FOUND);
        }

        @ParameterizedTest(name = "[{index}] code = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenCodeIsNullOrBlank(String code) {
            assertThatThrownBy(() -> locationService.getByCode(code))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_BLANK);

            verifyNoInteractions(locationRepository);
        }
    }

    @Nested
    class GetById {

        @Test
        void shouldReturnLocation() {
            Location entity = LocationTestData.entityBuilder().id(1L).build();
            LocationResponse response = LocationTestData.response();

            when(locationRepository.findByIdAndIsActiveTrue(1L)).thenReturn(Optional.of(entity));
            when(locationMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(locationService.getById(1L)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(locationRepository.findByIdAndIsActiveTrue(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> locationService.getById(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_NOT_FOUND);
        }
    }

    @Nested
    class GetAll {

        private final Pageable pageable = PageRequest.of(0, 10);
        private final Location entity = LocationTestData.entityBuilder().id(1L).build();
        private final LocationResponse response = LocationTestData.response();
        private final Page<Location> page = new PageImpl<>(List.of(entity), pageable, 1);
        private final LocationType type = LocationType.RECEIVING;

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldReturnAllActiveWhenNoFiltersProvided(String query) {
            when(locationRepository.findAllByIsActiveTrue(pageable)).thenReturn(page);
            when(locationMapper.toResponseDto(entity)).thenReturn(response);

            Page<LocationResponse> result = locationService.getAll(null, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(locationRepository).findAllByIsActiveTrue(pageable);
            verify(locationRepository, never()).searchActive(anyString(), any(Pageable.class));
            verify(locationRepository, never()).findAllByTypeAndIsActiveTrue(any(), any());
        }

        @Test
        void shouldSearchWhenOnlyQueryProvided() {
            when(locationRepository.searchActive("recv", pageable)).thenReturn(page);
            when(locationMapper.toResponseDto(entity)).thenReturn(response);

            Page<LocationResponse> result = locationService.getAll(null, "recv", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(locationRepository).searchActive("recv", pageable);
            verify(locationRepository, never()).findAllByIsActiveTrue(any(Pageable.class));
            verify(locationRepository, never()).searchActiveByType(any(), anyString(), any());
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldFilterByTypeWhenOnlyTypeProvided(String query) {
            when(locationRepository.findAllByTypeAndIsActiveTrue(type, pageable)).thenReturn(page);
            when(locationMapper.toResponseDto(entity)).thenReturn(response);

            Page<LocationResponse> result = locationService.getAll(type, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(locationRepository).findAllByTypeAndIsActiveTrue(type, pageable);
            verify(locationRepository, never()).searchActive(anyString(), any(Pageable.class));
            verify(locationRepository, never()).findAllByIsActiveTrue(any(Pageable.class));
        }

        @Test
        void shouldSearchWithinTypeWhenBothTypeAndQueryProvided() {
            when(locationRepository.searchActiveByType(type, "recv", pageable)).thenReturn(page);
            when(locationMapper.toResponseDto(entity)).thenReturn(response);

            Page<LocationResponse> result = locationService.getAll(type, "recv", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(locationRepository).searchActiveByType(type, "recv", pageable);
            verify(locationRepository, never()).searchActive(anyString(), any(Pageable.class));
            verify(locationRepository, never()).findAllByTypeAndIsActiveTrue(any(), any());
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldReplaceNameAndFields() {
            LocationRequest request = LocationTestData.request("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();
            Location saved = LocationTestData.entityBuilder().id(1L).code("RECV-02").build();
            LocationResponse response = LocationTestData.response();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.existsByCodeIgnoreCaseAndIdNot("RECV-02", 1L)).thenReturn(false);
            when(locationRepository.saveAndFlush(entity)).thenReturn(saved);
            when(locationMapper.toResponseDto(saved)).thenReturn(response);

            LocationResponse result = locationService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getCode()).isEqualTo("RECV-02");
            verify(locationMapper).updateEntityFromPut(request, entity);
        }

        @Test
        void shouldNotCheckUniquenessWhenCodeUnchanged() {
            LocationRequest request = LocationTestData.request("recv-01");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.saveAndFlush(entity)).thenReturn(entity);
            when(locationMapper.toResponseDto(entity)).thenReturn(LocationTestData.response());

            locationService.replace(1L, request);

            verify(locationRepository, never()).existsByCodeIgnoreCaseAndIdNot(anyString(), anyLong());
        }

        @Test
        void shouldThrowWhenUpdatedCodeExists() {
            LocationRequest request = LocationTestData.request("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.existsByCodeIgnoreCaseAndIdNot("RECV-02", 1L)).thenReturn(true);

            assertThatThrownBy(() -> locationService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_DUPLICATE);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenLocationIsDeleted() {
            LocationRequest request = LocationTestData.request("recv-01");
            Location entity = LocationTestData.entityBuilder().id(1L).isActive(false).build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> locationService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_ALREADY_DELETED);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            LocationRequest request = LocationTestData.request("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.existsByCodeIgnoreCaseAndIdNot("RECV-02", 1L)).thenReturn(false);
            when(locationRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> locationService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_DUPLICATE);
        }

        @Test
        void shouldThrowWhenNotFound() {
            LocationRequest request = LocationTestData.request("recv-02");
            when(locationRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> locationService.replace(99L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_NOT_FOUND);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "[{index}] code = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenCodeIsNullOrBlank(String code) {
            LocationRequest request = LocationTestData.request(code);
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> locationService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_BLANK);

            verifyNoInteractions(locationMapper);
            verify(locationRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Patch {

        @Test
        void shouldPatchOnlyCode() {
            LocationPatchRequest request = LocationTestData.patchRequest("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();
            Location saved = LocationTestData.entityBuilder().id(1L).code("RECV-02").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.existsByCodeIgnoreCaseAndIdNot("RECV-02", 1L)).thenReturn(false);
            when(locationRepository.saveAndFlush(entity)).thenReturn(saved);
            when(locationMapper.toResponseDto(saved)).thenReturn(LocationTestData.response());

            locationService.patch(1L, request);

            assertThat(entity.getCode()).isEqualTo("RECV-02");
            verify(locationMapper).updateEntityFromPatch(request, entity);
        }

        @Test
        void shouldPatchSkipUniquenessWhenCodeUnchanged() {
            LocationPatchRequest request = LocationTestData.patchRequest("recv-01");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.saveAndFlush(entity)).thenReturn(entity);
            when(locationMapper.toResponseDto(entity)).thenReturn(LocationTestData.response());

            locationService.patch(1L, request);

            verify(locationRepository, never()).existsByCodeIgnoreCaseAndIdNot(anyString(), anyLong());
        }

        @Test
        void shouldThrowWhenLocationIsDeleted() {
            LocationPatchRequest request = LocationTestData.patchRequest("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).isActive(false).build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> locationService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_ALREADY_DELETED);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldPatchWithoutCode() {
            LocationPatchRequest request = LocationTestData.patchRequest(null); // или конструктор с null для code
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.saveAndFlush(entity)).thenReturn(entity);
            when(locationMapper.toResponseDto(entity)).thenReturn(LocationTestData.response());

            locationService.patch(1L, request);

            verify(locationRepository, never()).existsByCodeIgnoreCaseAndIdNot(anyString(), anyLong());
            verify(locationMapper).updateEntityFromPatch(request, entity);
            verify(locationRepository).saveAndFlush(entity);
        }

        @Test
        void shouldThrowWhenUpdatedCodeExists() {
            LocationPatchRequest request = LocationTestData.patchRequest("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.existsByCodeIgnoreCaseAndIdNot("RECV-02", 1L)).thenReturn(true);

            assertThatThrownBy(() -> locationService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_DUPLICATE);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "[{index}] code = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldThrowWhenCodeIsBlank(String code) {
            LocationPatchRequest request = LocationTestData.patchRequest(code);
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> locationService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_BLANK);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenNotFound() {
            LocationPatchRequest request = LocationTestData.patchRequest("recv-02");
            when(locationRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> locationService.patch(99L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_NOT_FOUND);

            verify(locationRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            LocationPatchRequest request = LocationTestData.patchRequest("recv-02");
            Location entity = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.existsByCodeIgnoreCaseAndIdNot("RECV-02", 1L)).thenReturn(false);
            when(locationRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> locationService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_CODE_DUPLICATE);
        }

    }

    @Nested
    class Delete {

        @Test
        void shouldSoftDelete() {
            Location entity = LocationTestData.entityBuilder().id(1L).build();
            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            locationService.delete(1L);

            assertThat(entity.getIsActive()).isFalse();
            verify(locationRepository).save(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(locationRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> locationService.delete(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_NOT_FOUND);

            verify(locationRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenAlreadyDeleted() {
            Location entity = LocationTestData.entityBuilder().id(1L).isActive(false).build();
            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> locationService.delete(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_ALREADY_DELETED);

            verify(locationRepository, never()).save(any());
        }
    }

    @Nested
    class Activate {

        @Test
        void shouldRestoreDeleted() {
            Location entity = LocationTestData.entityBuilder().id(1L).isActive(false).build();
            LocationResponse response = LocationTestData.response();

            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(locationRepository.save(entity)).thenReturn(entity);
            when(locationMapper.toResponseDto(entity)).thenReturn(response);

            LocationResponse result = locationService.activate(1L);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getIsActive()).isTrue();
            verify(locationRepository).save(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(locationRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> locationService.activate(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_NOT_FOUND);

            verify(locationRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenAlreadyActive() {
            Location entity = LocationTestData.entityBuilder().id(1L).isActive(true).build();
            when(locationRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> locationService.activate(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(LOCATION_ALREADY_ACTIVE);

            verify(locationRepository, never()).save(any());
        }
    }

    @Nested
    class FindByType {

        @Test
        void shouldReturnLocations() {
            LocationType type = LocationType.RECEIVING;
            Location l1 = LocationTestData.entityBuilder().code("RECV-01").build();
            Location l2 = LocationTestData.entityBuilder().code("RECV-02").build();

            when(locationRepository.findByType(type)).thenReturn(List.of(l1, l2));

            List<Location> result = locationService.findByType(type);

            assertThat(result).containsExactly(l1, l2);
        }

        @Test
        void shouldReturnEmptyListWhenNoneFound() {
            when(locationRepository.findByType(LocationType.RECEIVING)).thenReturn(List.of());

            assertThat(locationService.findByType(LocationType.RECEIVING)).isEmpty();
        }
    }

    @Nested
    class GetLocationsByCodes {

        @Test
        void shouldReturnMapKeyedByUppercaseCode() {
            List<String> codes = List.of("recv-01", "recv-02");
            Location l1 = LocationTestData.entityBuilder().code("RECV-01").build();
            Location l2 = LocationTestData.entityBuilder().code("RECV-02").build();

            when(locationRepository.findByCodeInIgnoreCase(codes)).thenReturn(List.of(l1, l2));

            Map<String, Location> result = locationService.getLocationsByCodes(codes);

            assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of("RECV-01", l1, "RECV-02", l2));
        }

        @ParameterizedTest
        @NullAndEmptySource
        void shouldReturnEmptyMapWhenCodesNullOrEmpty(Collection<String> codes) {
            assertThat(locationService.getLocationsByCodes(codes)).isEmpty();
            verifyNoInteractions(locationRepository);
        }

        @Test
        void shouldNormalizeKeysToUppercaseEvenIfEntityCodeIsLowercase() {
            List<String> codes = List.of("recv-01");
            Location entity = LocationTestData.entityBuilder().code("recv-01").build();

            when(locationRepository.findByCodeInIgnoreCase(codes)).thenReturn(List.of(entity));

            Map<String, Location> result = locationService.getLocationsByCodes(codes);

            assertThat(result).containsEntry("RECV-01", entity);
        }

        @Test
        void shouldKeepFirstLocationWhenDuplicateCodesReturned() {
            List<String> codes = List.of("RECV-01");
            Location first = LocationTestData.entityBuilder().id(1L).code("RECV-01").build();
            Location duplicate = LocationTestData.entityBuilder().id(2L).code("recv-01").build();

            when(locationRepository.findByCodeInIgnoreCase(codes)).thenReturn(List.of(first, duplicate));

            Map<String, Location> result = locationService.getLocationsByCodes(codes);

            assertThat(result).hasSize(1);
            assertThat(result.get("RECV-01")).isEqualTo(first);
        }

        @Test
        void shouldReturnOnlyFoundLocationsWhenSomeMissing() {
            List<String> codes = List.of("RECV-01", "UNKNOWN-99");
            Location l1 = LocationTestData.entityBuilder().code("RECV-01").build();

            when(locationRepository.findByCodeInIgnoreCase(codes)).thenReturn(List.of(l1));

            Map<String, Location> result = locationService.getLocationsByCodes(codes);

            assertThat(result).containsExactlyEntriesOf(Map.of("RECV-01", l1));
        }
    }
}