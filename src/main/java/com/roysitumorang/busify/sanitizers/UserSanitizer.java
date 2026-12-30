package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.User;
import com.roysitumorang.busify.router.RequestBody;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Reads the bodies of the user routes. */
public final class UserSanitizer {
    private static final int MINIMUM_PASSWORD_LENGTH = 8;

    private UserSanitizer() {
    }

    public record SignIn(String username, String password) {
    }

    public record PasswordChange(String currentPassword, String newPassword) {
    }

    public static SignIn signIn(RequestBody body) {
        SignIn request = new SignIn(body.text("username", 50), password(body, "password", 1));
        body.finish();
        return request;
    }

    /** For a new account: with its first password. */
    public static User.Input newUser(RequestBody body) {
        return read(body, password(body, "password", MINIMUM_PASSWORD_LENGTH));
    }

    public static User.Input existingUser(RequestBody body) {
        return read(body, null);
    }

    public static PasswordChange ownPassword(RequestBody body) {
        PasswordChange request = new PasswordChange(
                password(body, "current_password", 1), password(body, "new_password", MINIMUM_PASSWORD_LENGTH));
        body.finish();
        return request;
    }

    public static String newPassword(RequestBody body) {
        String password = password(body, "new_password", MINIMUM_PASSWORD_LENGTH);
        body.finish();
        return password;
    }

    private static User.Input read(RequestBody body, String password) {
        User.Input input = new User.Input(
                body.text("username", 50),
                body.text("full_name", 100),
                body.choice("role", Role.class),
                body.optionalUuid("employee_id"),
                password);
        body.require(
                input.username() == null || input.username().matches("[A-Za-z0-9._-]{3,50}"),
                "username",
                "must be 3 to 50 letters, digits, dots, dashes or underscores");
        body.finish();
        return input;
    }

    /** Passwords are sent base64-encoded, like in laukpauk. */
    private static String password(RequestBody body, String name, int minimumLength) {
        String encoded = body.text(name, 400);
        if (encoded == null) {
            return null;
        }
        try {
            String password = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            body.require(
                    password.length() >= minimumLength && password.length() <= 100,
                    name,
                    "must be " + minimumLength + " to 100 characters");
            return password;
        } catch (IllegalArgumentException exception) {
            body.require(false, name, "must be base64");
            return null;
        }
    }
}
