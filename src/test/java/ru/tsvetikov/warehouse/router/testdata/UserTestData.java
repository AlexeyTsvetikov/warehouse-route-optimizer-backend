package ru.tsvetikov.warehouse.router.testdata;

import ru.tsvetikov.warehouse.router.model.dto.request.ChangePasswordRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserPatchRequest;
import ru.tsvetikov.warehouse.router.model.entity.User;
import ru.tsvetikov.warehouse.router.model.dto.request.UserCreateRequest;
import ru.tsvetikov.warehouse.router.model.dto.request.UserPutRequest;
import ru.tsvetikov.warehouse.router.model.dto.response.UserResponse;
import ru.tsvetikov.warehouse.router.model.enums.Role;

public final class UserTestData {

    private UserTestData() {
    }

    public static UserCreateRequest createRequest(String username) {
        return new UserCreateRequest(username, "password", "Firstname",
                "Lastname", Role.PICKER);
    }

    public static UserCreateRequest createRequest() {
        return new UserCreateRequest("username", "password", "Firstname",
                "Lastname", Role.PICKER);
    }

    public static UserPutRequest updateRequest() {
        return new UserPutRequest("username", "Firstname",
                "Lastname", Role.PICKER);
    }

    public static UserPutRequest updateRequest(String username) {
        return new UserPutRequest(username, "Firstname",
                "Lastname", Role.PICKER);
    }

    public static User.UserBuilder entityBuilder() {
        return User.builder()
                .username("username")
                .passwordHash("hash")
                .firstName("Firstname")
                .lastName("Lastname")
                .role(Role.PICKER);
    }


    public static UserResponse response() {
        return new UserResponse(1L, "username", "Firstname", "Lastname", Role.PICKER,
                0.0, 0.0);
    }

    public static UserPatchRequest patchUsername(String username) {
        return new UserPatchRequest(username, null, null, null);
    }

    public static UserPatchRequest patchFirstName(String firstName) {
        return new UserPatchRequest(null, firstName, null, null);
    }

    public static ChangePasswordRequest changePasswordRequest() {
        return new ChangePasswordRequest("oldPassword", "newPassword");
    }
}
