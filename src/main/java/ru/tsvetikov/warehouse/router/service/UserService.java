package ru.tsvetikov.warehouse.router.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

import java.util.Locale;

import static ru.tsvetikov.warehouse.router.exception.ErrorCode.*;


@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserResponse create(UserCreateRequest request) {
        String username = normalizeUsername(request.username());
        checkUsernameUniqueness(username);

        User user = userMapper.toEntity(request);
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));

        return saveOrThrowDuplicate(user, username);
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        User user = userRepository.findByIdAndIsActiveTrue(id)
                .orElseThrow(() -> new BusinessException(USER_NOT_FOUND,
                        String.format("User with id %d not found", id)));
        return userMapper.toResponseDto(user);
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> getAll(Role role, String query, Pageable pageable) {
        boolean hasRole = role != null;
        boolean hasQuery = query != null && !query.isBlank();

        Page<User> page;
        if (hasRole && hasQuery) {
            page = userRepository.searchActiveByRoleAndQuery(role, query.trim(), pageable);
        } else if (hasRole) {
            page = userRepository.searchActiveByRole(role, pageable);
        } else if (hasQuery) {
            page = userRepository.searchActive(query.trim(), pageable);
        } else {
            page = userRepository.findAllByIsActiveTrue(pageable);
        }
        return page.map(userMapper::toResponseDto);
    }

    @Transactional(readOnly = true)
    public User getUserEntityByUserName(String username) {
        return userRepository.findByUsernameAndIsActiveTrue(username)
                .orElseThrow(() -> new BusinessException(USER_NOT_FOUND,
                        String.format("User with username '%s' not found", username)));
    }

    @Transactional
    public UserResponse replace(Long id, UserPutRequest request) {
        User user = findActiveUserOrThrow(id);
        String username = normalizeUsername(request.username());

        if (!username.equals(user.getUsername())) {
            checkUsernameUniquenessForUpdate(username, id);
            user.setUsername(username);
        }

        userMapper.updateEntityFromPut(request, user);
        return saveOrThrowDuplicate(user, username);
    }

    @Transactional
    public UserResponse patch(Long id, UserPatchRequest request) {
        User user = findActiveUserOrThrow(id);

        if (request.username() != null) {
            String username = normalizeUsername(request.username());
            if (!username.equals(user.getUsername())) {
                checkUsernameUniquenessForUpdate(username, id);
                user.setUsername(username);
            }
        }

        userMapper.updateEntityFromPatch(request, user);
        return saveOrThrowDuplicate(user, user.getUsername());
    }

    @Transactional
    public void delete(Long id) {
        User user = findUserOrThrow(id);

        if (!user.getIsActive()) {
            throw new BusinessException(USER_ALREADY_DELETED,
                    String.format("User with id %d is already deleted", id));
        }

        user.setIsActive(false);
        userRepository.save(user);
    }

    @Transactional
    public UserResponse activate(Long id) {
        User user = findUserOrThrow(id);

        if (user.getIsActive()) {
            throw new BusinessException(USER_ALREADY_ACTIVE,
                    String.format("User with id %d is already active", id));
        }

        user.setIsActive(true);
        return userMapper.toResponseDto(userRepository.save(user));
    }

    @Transactional
    public void changePasswordForCurrentUser(String username, ChangePasswordRequest request) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BusinessException(USER_NOT_FOUND,
                        String.format("User with username '%s' not found", username)));
        applyNewPassword(user, request);
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = findUserOrThrow(userId);
        applyNewPassword(user, request);
    }

    @Transactional
    public void updateLocation(Long id, Double x, Double y) {
        User user = findUserOrThrow(id);
        user.setLastKnownX(x);
        user.setLastKnownY(y);
    }

    private User findUserOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new BusinessException(USER_NOT_FOUND,
                        String.format("User with id %d not found", id)));
    }

    private User findActiveUserOrThrow(Long id) {
        User user = findUserOrThrow(id);
        if (!user.getIsActive()) {
            throw new BusinessException(USER_ALREADY_DELETED,
                    String.format("User with id %d is deleted. Use activate to restore it.", id));
        }
        return user;
    }

    private void applyNewPassword(User user, ChangePasswordRequest request) {
        if (!passwordEncoder.matches(request.oldPassword(), user.getPasswordHash())) {
            throw new BusinessException(USER_INVALID_OLD_PASSWORD, "Old password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
    }

    private UserResponse saveOrThrowDuplicate(User user, String usernameForMessage) {
        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(USER_USERNAME_DUPLICATE,
                    String.format("User with username '%s' already exists", usernameForMessage));
        }
        return userMapper.toResponseDto(saved);
    }

    private String normalizeUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new BusinessException(USER_USERNAME_BLANK);
        }
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private void checkUsernameUniqueness(String username) {
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessException(USER_USERNAME_DUPLICATE,
                    String.format("User with username '%s' already exists", username));
        }
    }

    private void checkUsernameUniquenessForUpdate(String username, Long id) {
        if (userRepository.existsByUsernameIgnoreCaseAndIdNot(username, id)) {
            throw new BusinessException(USER_USERNAME_DUPLICATE,
                    String.format("User with username '%s' already exists", username));
        }
    }
}