package com.roysitumorang.busify.services;

import com.roysitumorang.busify.config.ApplicationConfig;
import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.PasswordHasher;
import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.User;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.UserRepository;
import java.time.Instant;
import java.util.UUID;

/** Accounts and signing in. Rules: docs/specs/01-users.md. */
public final class UserService {
    /** Checked when the username is unknown, so that the answer takes as long as for a known one. */
    private static final String UNKNOWN_USER_HASH = PasswordHasher.hash("nobody has this password");

    private final Database database;
    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final CompanyClock clock;
    private final ApplicationConfig config;

    public UserService(
            Database database,
            UserRepository userRepository,
            TokenService tokenService,
            CompanyClock clock,
            ApplicationConfig config) {
        this.database = database;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.clock = clock;
        this.config = config;
    }

    public User.SignedIn signIn(String username, String password) {
        Instant now = clock.now();
        User user = userRepository.findByUsername(database, username).orElse(null);
        boolean isRight = PasswordHasher.matches(password, user == null ? UNKNOWN_USER_HASH : user.passwordHash());
        // USR-03: a locked account refuses even the right password
        if (user != null && user.isLocked(now)) {
            throw ApplicationException.notSignedIn("the account is locked after too many wrong passwords, try again later");
        }
        if (user == null || !isRight) {
            if (user != null) {
                userRepository.addFailedAttempt(
                        database, user.id(), config.loginMaxFailedAttempts(), now.plus(config.loginLockoutDuration()));
            }
            // USR-02: the same answer for a wrong username and a wrong password
            throw ApplicationException.notSignedIn("wrong username or password");
        }
        UUID tokenId = UUID.randomUUID();
        Instant expiredAt = now.plus(config.accessTokenAge());
        database.inTransaction(transaction -> {
            userRepository.clearFailedAttempts(transaction, user.id());
            userRepository.insertToken(transaction, tokenId, user.id(), now, expiredAt);
            return null;
        });
        return new User.SignedIn(tokenService.create(tokenId, user.id(), now, expiredAt), expiredAt, user);
    }

    /** Turns the Authorization header into the user, or answers 401. */
    public CurrentUser authenticate(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            throw ApplicationException.notSignedIn("please sign in");
        }
        Instant now = clock.now();
        return tokenService.verify(authorizationHeader.substring("Bearer ".length()).strip(), now)
                .flatMap(tokenId -> userRepository.findCurrentUser(database, tokenId, now))
                .orElseThrow(() -> ApplicationException.notSignedIn("your sign-in has ended, please sign in again"));
    }

    public void signOut(CurrentUser currentUser) {
        userRepository.deleteToken(database, currentUser.tokenId());
    }

    public Page<User> findUsers(User.Filter filter, PageRequest page) {
        return userRepository.findUsers(database, filter, page);
    }

    public User findUser(UUID id) {
        return userRepository.findUser(database, id).orElseThrow(() -> ApplicationException.notFound("user"));
    }

    /** @param createdBy null when the command line makes the first owner */
    public User create(User.Input input, UUID createdBy) {
        return userRepository.insert(database, input, PasswordHasher.hash(input.password()), createdBy, clock.now());
    }

    public User update(UUID id, User.Input input, CurrentUser currentUser) {
        // USR-05: an owner can't lock themselves out
        if (id.equals(currentUser.id()) && input.role() != currentUser.role()) {
            throw ApplicationException.ruleBroken("you can't change your own role");
        }
        return userRepository.update(database, id, input, currentUser.id(), clock.now())
                .orElseThrow(() -> ApplicationException.notFound("user"));
    }

    public void delete(UUID id, CurrentUser currentUser) {
        if (id.equals(currentUser.id())) {
            throw ApplicationException.ruleBroken("you can't delete your own account");
        }
        database.inTransaction(transaction -> {
            userRepository.delete(transaction, id, currentUser.id(), clock.now());
            userRepository.deleteTokensOfUser(transaction, id);
            return null;
        });
    }

    public void changeOwnPassword(CurrentUser currentUser, String currentPassword, String newPassword) {
        User user = findUser(currentUser.id());
        if (!PasswordHasher.matches(currentPassword, user.passwordHash())) {
            throw ApplicationException.ruleBroken("the current password is wrong");
        }
        setPassword(user.id(), newPassword, currentUser);
    }

    /** USR-04: a new password signs the account out everywhere. */
    public void setPassword(UUID id, String newPassword, CurrentUser currentUser) {
        findUser(id);
        String passwordHash = PasswordHasher.hash(newPassword);
        database.inTransaction(transaction -> {
            userRepository.updatePassword(transaction, id, passwordHash, currentUser.id(), clock.now());
            userRepository.deleteTokensOfUser(transaction, id);
            return null;
        });
    }

    public void deleteExpiredTokens() {
        userRepository.deleteExpiredTokens(database, clock.now());
    }
}
