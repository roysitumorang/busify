package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.User;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Tables users and access_tokens. */
public final class UserRepository {
    private static final String COLUMNS = """
            users.id, users.username, users.full_name, users.role, users.employee_id, users.password_hash
            , users.locked_until, users.created_at, users.updated_at""";
    private static final PageQuery PAGE = new PageQuery("users", COLUMNS, "", "users.username, users.id");

    public Page<User> findUsers(SqlSession session, User.Filter filter, PageRequest page) {
        SqlConditions conditions = new SqlConditions()
                .add("users.deleted_at IS NULL")
                .addIfPresent("users.role = ?", filter.role())
                .addKeyword("users.full_name", filter.keyword());
        return PAGE.find(session, conditions, page, UserRepository::map);
    }

    public Optional<User> findUser(SqlSession session, UUID id) {
        return session.findOne(
                UserRepository::map, "SELECT " + COLUMNS + " FROM users WHERE id = $1 AND deleted_at IS NULL", id);
    }

    public Optional<UUID> findIdByEmployee(SqlSession session, UUID employeeId) {
        return session.findOne(
                row -> row.uuid("id"),
                "SELECT id FROM users WHERE employee_id = $1 AND deleted_at IS NULL",
                employeeId);
    }

    public Optional<User> findByUsername(SqlSession session, String username) {
        return session.findOne(
                UserRepository::map,
                "SELECT " + COLUMNS + " FROM users WHERE username = $1 AND deleted_at IS NULL",
                username);
    }

    public User insert(SqlSession session, User.Input input, String passwordHash, UUID createdBy, Instant now) {
        return session.findExactlyOne(
                UserRepository::map,
                """
                INSERT INTO users (
                    username, full_name, role, employee_id, password_hash
                    , created_by, created_at, updated_by, updated_at
                ) VALUES ($1, $2, $3, $4, $5, $6, $7, $6, $7)
                RETURNING """ + " " + COLUMNS,
                input.username(), input.fullName(), input.role(), input.employeeId(), passwordHash, createdBy, now);
    }

    public Optional<User> update(SqlSession session, UUID id, User.Input input, UUID updatedBy, Instant now) {
        return session.findOne(
                UserRepository::map,
                """
                UPDATE users SET
                    username = $1, full_name = $2, role = $3, employee_id = $4, updated_by = $5, updated_at = $6
                WHERE id = $7 AND deleted_at IS NULL
                RETURNING """ + " " + COLUMNS,
                input.username(), input.fullName(), input.role(), input.employeeId(), updatedBy, now, id);
    }

    public void updatePassword(SqlSession session, UUID id, String passwordHash, UUID updatedBy, Instant now) {
        session.execute(
                """
                UPDATE users SET
                    password_hash = $1, failed_attempts = 0, locked_until = NULL, updated_by = $2, updated_at = $3
                WHERE id = $4""",
                passwordHash, updatedBy, now, id);
    }

    public void delete(SqlSession session, UUID id, UUID deletedBy, Instant now) {
        SoftDeletion.delete(session, "users", "user", id, deletedBy, now);
    }

    /** Counts a wrong password, and locks the account at the {@code maximum}-th in a row. */
    public void addFailedAttempt(SqlSession session, UUID id, int maximum, Instant lockUntil) {
        session.execute(
                """
                UPDATE users SET
                    failed_attempts = CASE WHEN failed_attempts + 1 >= $1 THEN 0 ELSE failed_attempts + 1 END
                    , locked_until = CASE WHEN failed_attempts + 1 >= $1 THEN $2 ELSE locked_until END
                WHERE id = $3""",
                maximum, lockUntil, id);
    }

    public void clearFailedAttempts(SqlSession session, UUID id) {
        session.execute("UPDATE users SET failed_attempts = 0, locked_until = NULL WHERE id = $1", id);
    }

    public void insertToken(SqlSession session, UUID tokenId, UUID userId, Instant createdAt, Instant expiredAt) {
        session.execute(
                "INSERT INTO access_tokens (id, user_id, created_at, expired_at) VALUES ($1, $2, $3, $4)",
                tokenId, userId, createdAt, expiredAt);
    }

    /** The user of a token that still works; the role and employee are read fresh from the account. */
    public Optional<CurrentUser> findCurrentUser(SqlSession session, UUID tokenId, Instant now) {
        return session.findOne(
                row -> new CurrentUser(
                        row.uuid("id"), row.choice("role", Role.class), row.uuid("employee_id"), tokenId),
                """
                SELECT users.id, users.role, users.employee_id
                FROM access_tokens
                JOIN users ON users.id = access_tokens.user_id
                WHERE access_tokens.id = $1 AND access_tokens.expired_at > $2 AND users.deleted_at IS NULL""",
                tokenId, now);
    }

    public void deleteToken(SqlSession session, UUID tokenId) {
        session.execute("DELETE FROM access_tokens WHERE id = $1", tokenId);
    }

    public void deleteTokensOfUser(SqlSession session, UUID userId) {
        session.execute("DELETE FROM access_tokens WHERE user_id = $1", userId);
    }

    public int deleteExpiredTokens(SqlSession session, Instant now) {
        return session.execute("DELETE FROM access_tokens WHERE expired_at <= $1", now);
    }

    private static User map(ResultRow row) {
        return new User(
                row.uuid("id"),
                row.text("username"),
                row.text("full_name"),
                row.choice("role", Role.class),
                row.uuid("employee_id"),
                row.text("password_hash"),
                row.time("locked_until"),
                row.time("created_at"),
                row.time("updated_at"));
    }
}
