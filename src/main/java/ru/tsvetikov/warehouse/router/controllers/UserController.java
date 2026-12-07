package ru.tsvetikov.warehouse.router.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import ru.tsvetikov.warehouse.router.model.dto.request.ChangePasswordRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserCreateRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserPatchRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserPutRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.UserResponse;
import ru.tsvetikov.warehouse.router.model.enums.Role;
import ru.tsvetikov.warehouse.router.service.UserService;
import ru.tsvetikov.warehouse.router.utils.PageRequestFactory;
import ru.tsvetikov.warehouse.router.web.SortingFields;

@Tag(name = "Users", description = "Управление пользователями системы")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "Создать нового пользователя")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse create(@RequestBody @Valid UserCreateRequest request) {
        return userService.create(request);
    }

    @Operation(summary = "Получить пользователя по ID")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public UserResponse getById(@PathVariable Long id) {
        return userService.getById(id);
    }

    @Operation(summary = "Получить всех пользователей с пагинацией, фильтром по роли и поиском")
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public Page<UserResponse> getAll(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "1") @Min(1) Integer page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) Integer perPage,
            @RequestParam(defaultValue = "username") String sort,
            @RequestParam(defaultValue = "ASC") Sort.Direction order
    ) {
        Pageable pageable = PageRequestFactory.create(
                page, perPage, sort, order,
                SortingFields.USER, SortingFields.USER_DEFAULT);

        return userService.getAll(role, search, pageable);
    }

    @Operation(summary = "Полная замена данных пользователя")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse replace(@PathVariable Long id, @RequestBody @Valid UserPutRequest request) {
        return userService.replace(id, request);
    }

    @Operation(summary = "Частичное обновление данных пользователя")
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse patch(@PathVariable Long id, @RequestBody @Valid UserPatchRequest request) {
        return userService.patch(id, request);
    }

    @Operation(summary = "Изменить пароль пользователя (админ)")
    @PostMapping("/{id}/change-password")
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasRole('ADMIN')")
    public void changePassword(@PathVariable Long id,
                               @RequestBody @Valid ChangePasswordRequest request) {
        userService.changePassword(id, request);
    }

    @Operation(summary = "Изменить собственный пароль")
    @PostMapping("/change-password/self")
    @ResponseStatus(HttpStatus.OK)
    public void changeOwnPassword(@AuthenticationPrincipal UserDetails userDetails,
                                  @RequestBody @Valid ChangePasswordRequest request) {
        userService.changePasswordForCurrentUser(userDetails.getUsername(), request);
    }

    @Operation(summary = "Удалить пользователя")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void delete(@PathVariable Long id) {
        userService.delete(id);
    }

    @Operation(summary = "Восстановить пользователя")
    @PostMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse activate(@PathVariable Long id) {
        return userService.activate(id);
    }

    @Operation(summary = "Обновить местоположение пользователя")
    @PatchMapping("/{id}/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'PICKER', 'DRIVER')")
    public void updateLocation(@PathVariable Long id,
                               @RequestParam Double x,
                               @RequestParam Double y) {
        userService.updateLocation(id, x, y);
    }
}