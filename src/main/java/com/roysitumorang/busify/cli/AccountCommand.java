package com.roysitumorang.busify.cli;

import com.roysitumorang.busify.config.ApplicationConfig;
import com.roysitumorang.busify.config.Environment;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.User;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.UserRepository;
import com.roysitumorang.busify.services.TokenService;
import com.roysitumorang.busify.services.UserService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Objects;

/** {@code account create_owner}: the first account, which then creates the others through the API. */
final class AccountCommand {
    private AccountCommand() {
    }

    static void createOwner(String username, String fullName) throws IOException {
        ApplicationConfig config = ApplicationConfig.from(Environment.load());
        String password = readPassword();
        if (password.length() < 8) {
            throw new IllegalArgumentException("the password must be at least 8 characters");
        }
        try (Database database = new Database(config.databaseUrl(), 2)) {
            UserService userService = new UserService(
                    database,
                    new UserRepository(),
                    new TokenService(config.jwtIssuer(), config.rsaPrivateKey(), config.rsaPublicKey()),
                    new CompanyClock(Clock.systemUTC(), config.timeZone()),
                    config);
            User owner = userService.create(new User.Input(username, fullName, Role.OWNER, null, password), null);
            System.out.println("owner " + owner.username() + " created");
        }
    }

    /** From the keyboard without showing it, or the first line of a pipe in scripts. */
    private static String readPassword() throws IOException {
        if (System.console() != null && System.console().isTerminal()) {
            return new String(System.console().readPassword("Password: "));
        }
        return Objects.requireNonNullElse(
                new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine(),
                "");
    }
}
