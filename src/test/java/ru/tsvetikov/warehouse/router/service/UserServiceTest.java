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
import org.springframework.security.crypto.password.PasswordEncoder;
import ru.tsvetikov.warehouse.router.exception.BusinessException;
import ru.tsvetikov.warehouse.router.model.dto.request.UserPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserPutRequest;
import ru.tsvetikov.warehouse.router.model.entity.User;
import ru.tsvetikov.warehouse.router.model.repository.UserRepository;
import ru.tsvetikov.warehouse.router.model.dto.request.ChangePasswordRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserCreateRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.UserResponse;
import ru.tsvetikov.warehouse.router.model.enums.Role;
import ru.tsvetikov.warehouse.router.model.mapper.UserMapper;
import ru.tsvetikov.warehouse.router.testdata.UserTestData;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    @Nested
    class Create {

        @Test
        void shouldCreateUser() {
            UserCreateRequest request = UserTestData.createRequest("  UserName  ");
            User user = UserTestData.entityBuilder().username(null).passwordHash(null).build();
            UserResponse response = UserTestData.response();

            when(userRepository.existsByUsernameIgnoreCase("username")).thenReturn(false);
            when(userMapper.toEntity(request)).thenReturn(user);
            when(passwordEncoder.encode("password")).thenReturn("encodedHash");
            when(userRepository.saveAndFlush(user)).thenReturn(user);
            when(userMapper.toResponseDto(user)).thenReturn(response);

            UserResponse result = userService.create(request);

            assertThat(result).isEqualTo(response);
            assertThat(user.getUsername()).isEqualTo("username");
            assertThat(user.getPasswordHash()).isEqualTo("encodedHash");
        }

        @Test
        void shouldThrowWhenUsernameExists() {
            UserCreateRequest request = UserTestData.createRequest();
            when(userRepository.existsByUsernameIgnoreCase("username")).thenReturn(true);

            assertThatThrownBy(() -> userService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_DUPLICATE);

            verifyNoInteractions(userMapper, passwordEncoder);
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            UserCreateRequest request = UserTestData.createRequest();
            User user = UserTestData.entityBuilder().build();

            when(userRepository.existsByUsernameIgnoreCase("username")).thenReturn(false);
            when(userMapper.toEntity(request)).thenReturn(user);
            when(passwordEncoder.encode("password")).thenReturn("encodedHash");
            when(userRepository.saveAndFlush(user)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> userService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_DUPLICATE);
        }

        @ParameterizedTest(name = "[{index}] username = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenUsernameIsNullOrBlank(String username) {
            UserCreateRequest request = UserTestData.createRequest(username);

            assertThatThrownBy(() -> userService.create(request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_BLANK);

            verifyNoInteractions(userMapper, passwordEncoder);
            verify(userRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class GetById {

        @Test
        void shouldReturnUser() {
            User entity = UserTestData.entityBuilder().id(1L).build();
            UserResponse response = UserTestData.response();

            when(userRepository.findByIdAndIsActiveTrue(1L)).thenReturn(Optional.of(entity));
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            assertThat(userService.getById(1L)).isEqualTo(response);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(userRepository.findByIdAndIsActiveTrue(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getById(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);

            verifyNoInteractions(userMapper);
        }
    }

    @Nested
    class GetAll {

        private final Pageable pageable = PageRequest.of(0, 10);
        private final User entity = UserTestData.entityBuilder().id(1L).build();
        private final UserResponse response = UserTestData.response();
        private final Page<User> page = new PageImpl<>(List.of(entity), pageable, 1);

        @Test
        void shouldReturnAllActiveWhenNoFilters() {
            when(userRepository.findAllByIsActiveTrue(pageable)).thenReturn(page);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            Page<UserResponse> result = userService.getAll(null, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(userRepository).findAllByIsActiveTrue(pageable);
        }

        @Test
        void shouldSearchWhenOnlyQueryProvided() {
            when(userRepository.searchActive("ivan", pageable)).thenReturn(page);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            Page<UserResponse> result = userService.getAll(null, "  ivan  ", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(userRepository).searchActive("ivan", pageable);
        }

        @Test
        void shouldFilterByRoleWhenOnlyRoleProvided() {
            when(userRepository.searchActiveByRole(Role.PICKER, pageable)).thenReturn(page);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            Page<UserResponse> result = userService.getAll(Role.PICKER, null, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(userRepository).searchActiveByRole(Role.PICKER, pageable);
        }

        @Test
        void shouldSearchWithinRoleWhenBothProvided() {
            when(userRepository.searchActiveByRoleAndQuery(Role.PICKER, "ivan", pageable)).thenReturn(page);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            Page<UserResponse> result = userService.getAll(Role.PICKER, "  ivan  ", pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(userRepository).searchActiveByRoleAndQuery(Role.PICKER, "ivan", pageable);
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldFilterByRoleWhenQueryIsBlank(String query) {
            when(userRepository.searchActiveByRole(Role.PICKER, pageable)).thenReturn(page);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            Page<UserResponse> result = userService.getAll(Role.PICKER, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(userRepository).searchActiveByRole(Role.PICKER, pageable);
            verify(userRepository, never()).searchActiveByRoleAndQuery(any(), anyString(), any());
        }

        @ParameterizedTest(name = "[{index}] query = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldReturnAllActiveWhenRoleIsNullAndQueryIsBlank(String query) {
            when(userRepository.findAllByIsActiveTrue(pageable)).thenReturn(page);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            Page<UserResponse> result = userService.getAll(null, query, pageable);

            assertThat(result.getContent()).containsExactly(response);
            verify(userRepository).findAllByIsActiveTrue(pageable);
            verify(userRepository, never()).searchActive(anyString(), any());
        }
    }

    @Nested
    class GetUserEntityByUserName {

        @Test
        void shouldReturnUser() {
            String username = "username";
            User entity = UserTestData.entityBuilder().build();

            when(userRepository.findByUsernameAndIsActiveTrue(username)).thenReturn(Optional.of(entity));

            User result = userService.getUserEntityByUserName(username);

            assertThat(result).isEqualTo(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            String username = "unknown";
            when(userRepository.findByUsernameAndIsActiveTrue(username)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getUserEntityByUserName(username))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);
        }
    }

    @Nested
    class Replace {

        @Test
        void shouldReplaceUserAndChangeUsername() {
            UserPutRequest request = UserTestData.updateRequest("  NewUser  ");
            User entity = UserTestData.entityBuilder().id(1L).build();
            UserResponse response = UserTestData.response();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.existsByUsernameIgnoreCaseAndIdNot("newuser", 1L)).thenReturn(false);
            when(userRepository.saveAndFlush(entity)).thenReturn(entity);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            UserResponse result = userService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getUsername()).isEqualTo("newuser");
            verify(userMapper).updateEntityFromPut(request, entity);
        }

        @Test
        void shouldNotCheckUniquenessWhenUsernameUnchanged() {
            UserPutRequest request = UserTestData.updateRequest("  UserName  ");
            User entity = UserTestData.entityBuilder().id(1L).build();
            UserResponse response = UserTestData.response();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.saveAndFlush(entity)).thenReturn(entity);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            UserResponse result = userService.replace(1L, request);

            assertThat(result).isEqualTo(response);
            verify(userRepository, never()).existsByUsernameIgnoreCaseAndIdNot(anyString(), anyLong());
            verify(userMapper).updateEntityFromPut(request, entity);
        }

        @Test
        void shouldThrowWhenUpdatedUsernameExists() {
            UserPutRequest request = UserTestData.updateRequest("newuser");
            User entity = UserTestData.entityBuilder().id(1L).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.existsByUsernameIgnoreCaseAndIdNot("newuser", 1L)).thenReturn(true);

            assertThatThrownBy(() -> userService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_DUPLICATE);

            verifyNoInteractions(userMapper);
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowDuplicateOnRaceCondition() {
            UserPutRequest request = UserTestData.updateRequest("newuser");
            User entity = UserTestData.entityBuilder().id(1L).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.existsByUsernameIgnoreCaseAndIdNot("newuser", 1L)).thenReturn(false);
            when(userRepository.saveAndFlush(entity)).thenThrow(new DataIntegrityViolationException("unique"));

            assertThatThrownBy(() -> userService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_DUPLICATE);
        }

        @Test
        void shouldThrowWhenReplacingDeletedUser() {
            UserPutRequest request = UserTestData.updateRequest();
            User entity = UserTestData.entityBuilder().id(1L).isActive(false).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> userService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_ALREADY_DELETED);

            verifyNoInteractions(userMapper);
            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        void shouldThrowWhenUserNotFound() {
            UserPutRequest request = UserTestData.updateRequest();
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.replace(99L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);

            verifyNoInteractions(userMapper);
        }

        @ParameterizedTest(name = "[{index}] username = ''{0}''")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldThrowWhenUsernameIsNullOrBlank(String username) {
            UserPutRequest request = UserTestData.updateRequest(username);
            User entity = UserTestData.entityBuilder().id(1L).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> userService.replace(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_BLANK);

            verifyNoInteractions(userMapper);
            verify(userRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class Patch {

        @Test
        void shouldPatchOnlyFirstNameWhenUsernameIsNull() {
            UserPatchRequest request = UserTestData.patchFirstName("НовоеИмя");
            User entity = UserTestData.entityBuilder().id(1L).build();
            UserResponse response = UserTestData.response();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.saveAndFlush(entity)).thenReturn(entity);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            UserResponse result = userService.patch(1L, request);

            assertThat(result).isEqualTo(response);
            verify(userMapper).updateEntityFromPatch(request, entity);
            verify(userRepository, never()).existsByUsernameIgnoreCaseAndIdNot(anyString(), anyLong());
        }

        @Test
        void shouldPatchUsernameWhenChanged() {
            UserPatchRequest request = UserTestData.patchUsername("  NewUser  ");
            User entity = UserTestData.entityBuilder().id(1L).build();
            UserResponse response = UserTestData.response();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.existsByUsernameIgnoreCaseAndIdNot("newuser", 1L)).thenReturn(false);
            when(userRepository.saveAndFlush(entity)).thenReturn(entity);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            UserResponse result = userService.patch(1L, request);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getUsername()).isEqualTo("newuser");
            verify(userRepository).existsByUsernameIgnoreCaseAndIdNot("newuser", 1L);
            verify(userMapper).updateEntityFromPatch(request, entity);
        }

        @Test
        void shouldNotCheckUniquenessWhenUsernameIsSame() {
            UserPatchRequest request = UserTestData.patchUsername("  UserName  ");
            User entity = UserTestData.entityBuilder().id(1L).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.saveAndFlush(entity)).thenReturn(entity);
            when(userMapper.toResponseDto(entity)).thenReturn(UserTestData.response());

            userService.patch(1L, request);

            verify(userRepository, never()).existsByUsernameIgnoreCaseAndIdNot(anyString(), anyLong());
            assertThat(entity.getUsername()).isEqualTo("username");
        }

        @ParameterizedTest(name = "[{index}] username = ''{0}''")
        @ValueSource(strings = {"", "   ", "\t"})
        void shouldThrowWhenPatchedUsernameIsBlank(String blankUsername) {
            UserPatchRequest request = UserTestData.patchUsername(blankUsername);
            User entity = UserTestData.entityBuilder().id(1L).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> userService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_BLANK);

            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(userMapper);
        }

        @Test
        void shouldThrowWhenPatchedUsernameAlreadyExists() {
            UserPatchRequest request = UserTestData.patchUsername("newuser");
            User entity = UserTestData.entityBuilder().id(1L).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.existsByUsernameIgnoreCaseAndIdNot("newuser", 1L)).thenReturn(true);

            assertThatThrownBy(() -> userService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_USERNAME_DUPLICATE);

            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(userMapper);
        }

        @Test
        void shouldThrowWhenPatchingDeletedUser() {
            UserPatchRequest request = UserTestData.patchFirstName("НовоеИмя");
            User entity = UserTestData.entityBuilder().id(1L).isActive(false).build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> userService.patch(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_ALREADY_DELETED);

            verify(userRepository, never()).saveAndFlush(any());
            verifyNoInteractions(userMapper);
        }
    }

    @Nested
    class Delete {

        @Test
        void shouldSoftDelete() {
            User entity = UserTestData.entityBuilder().id(1L).build();
            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.save(entity)).thenReturn(entity);

            userService.delete(1L);

            assertThat(entity.getIsActive()).isFalse();
            verify(userRepository).save(entity);
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.delete(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);

            verify(userRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenAlreadyDeleted() {
            User entity = UserTestData.entityBuilder().id(1L).isActive(false).build();
            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> userService.delete(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_ALREADY_DELETED);

            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    class Activate {

        @Test
        void shouldRestoreDeleted() {
            User entity = UserTestData.entityBuilder().id(1L).isActive(false).build();
            UserResponse response = UserTestData.response();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(userRepository.save(entity)).thenReturn(entity);
            when(userMapper.toResponseDto(entity)).thenReturn(response);

            UserResponse result = userService.activate(1L);

            assertThat(result).isEqualTo(response);
            assertThat(entity.getIsActive()).isTrue();
        }

        @Test
        void shouldThrowWhenNotFound() {
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.activate(99L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);

            verify(userRepository, never()).save(any());
            verifyNoInteractions(userMapper);
        }

        @Test
        void shouldThrowWhenAlreadyActive() {
            User entity = UserTestData.entityBuilder().id(1L).isActive(true).build();
            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> userService.activate(1L))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_ALREADY_ACTIVE);

            verify(userRepository, never()).save(any());
            verifyNoInteractions(userMapper);
        }
    }

    @Nested
    class ChangePasswordForCurrentUser {

        @Test
        void shouldChangePassword() {
            ChangePasswordRequest request = UserTestData.changePasswordRequest();
            User entity = UserTestData.entityBuilder().passwordHash("oldHash").build();

            when(userRepository.findByUsername("username")).thenReturn(Optional.of(entity));
            when(passwordEncoder.matches("oldPassword", "oldHash")).thenReturn(true);
            when(passwordEncoder.encode("newPassword")).thenReturn("newHash");

            userService.changePasswordForCurrentUser("username", request);

            assertThat(entity.getPasswordHash()).isEqualTo("newHash");
            verify(userRepository).save(entity);
        }

        @Test
        void shouldThrowWhenUserNotFound() {
            ChangePasswordRequest request = UserTestData.changePasswordRequest();
            when(userRepository.findByUsername("unknown")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.changePasswordForCurrentUser("unknown", request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);

            verifyNoInteractions(passwordEncoder);
            verify(userRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenOldPasswordIsIncorrect() {
            ChangePasswordRequest request = UserTestData.changePasswordRequest();
            User entity = UserTestData.entityBuilder().passwordHash("oldHash").build();

            when(userRepository.findByUsername("username")).thenReturn(Optional.of(entity));
            when(passwordEncoder.matches("oldPassword", "oldHash")).thenReturn(false);

            assertThatThrownBy(() -> userService.changePasswordForCurrentUser("username", request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_INVALID_OLD_PASSWORD);

            verify(passwordEncoder, never()).encode(anyString());
            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    class ChangePassword {

        @Test
        void shouldChangePassword() {
            ChangePasswordRequest request = UserTestData.changePasswordRequest();
            User entity = UserTestData.entityBuilder().id(1L).passwordHash("oldHash").build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(passwordEncoder.matches("oldPassword", "oldHash")).thenReturn(true);
            when(passwordEncoder.encode("newPassword")).thenReturn("newHash");

            userService.changePassword(1L, request);

            assertThat(entity.getPasswordHash()).isEqualTo("newHash");
            verify(userRepository).save(entity);
        }

        @Test
        void shouldThrowWhenUserNotFound() {
            ChangePasswordRequest request = UserTestData.changePasswordRequest();
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.changePassword(99L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);

            verifyNoInteractions(passwordEncoder);
            verify(userRepository, never()).save(any());
        }

        @Test
        void shouldThrowWhenOldPasswordIsIncorrect() {
            ChangePasswordRequest request = UserTestData.changePasswordRequest();
            User entity = UserTestData.entityBuilder().id(1L).passwordHash("oldHash").build();

            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));
            when(passwordEncoder.matches("oldPassword", "oldHash")).thenReturn(false);

            assertThatThrownBy(() -> userService.changePassword(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_INVALID_OLD_PASSWORD);

            verify(passwordEncoder, never()).encode(anyString());
            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    class UpdateLocation {

        @Test
        void shouldUpdateLocation() {
            User entity = UserTestData.entityBuilder().id(1L).build();
            when(userRepository.findById(1L)).thenReturn(Optional.of(entity));

            userService.updateLocation(1L, 12.5, 34.8);

            assertThat(entity.getLastKnownX()).isEqualTo(12.5);
            assertThat(entity.getLastKnownY()).isEqualTo(34.8);
        }

        @Test
        void shouldThrowWhenUserNotFound() {
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.updateLocation(99L, 12.5, 34.8))
                    .isInstanceOf(BusinessException.class)
                    .extracting("code").isEqualTo(USER_NOT_FOUND);
        }
    }
}