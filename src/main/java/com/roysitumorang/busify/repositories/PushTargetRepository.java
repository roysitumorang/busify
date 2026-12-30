package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.models.CurrentUser;
import com.roysitumorang.busify.models.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Table push_targets: the browsers of signed-in users. */
public final class PushTargetRepository {
    /** A browser belongs to whoever signed in on it last. */
    public void save(SqlSession session, CurrentUser user, String installationId, Instant now) {
        session.execute(
                """
                INSERT INTO push_targets (user_id, access_token_id, firebase_installation_id, created_at)
                VALUES ($1, $2, $3, $4)
                ON CONFLICT (firebase_installation_id) DO UPDATE SET
                    user_id = excluded.user_id, access_token_id = excluded.access_token_id""",
                user.id(), user.tokenId(), installationId, now);
    }

    public void deleteOwn(SqlSession session, UUID userId, String installationId) {
        session.execute(
                "DELETE FROM push_targets WHERE user_id = $1 AND firebase_installation_id = $2", userId, installationId);
    }

    public void delete(SqlSession session, String installationId) {
        session.execute("DELETE FROM push_targets WHERE firebase_installation_id = $1", installationId);
    }

    /** The browsers of a role's people (owners included), or of one person, whose sign-in still works. */
    public List<String> findInstallationIds(SqlSession session, Role role, UUID userId, Instant now) {
        return session.findAll(
                row -> row.text("firebase_installation_id"),
                """
                SELECT push_targets.firebase_installation_id
                FROM push_targets
                JOIN access_tokens ON access_tokens.id = push_targets.access_token_id
                JOIN users ON users.id = push_targets.user_id
                WHERE access_tokens.expired_at > $1
                    AND users.deleted_at IS NULL
                    AND (users.id = $2 OR ($2::uuid IS NULL AND users.role IN ('owner', $3)))
                ORDER BY push_targets.id""",
                now, userId, role);
    }
}
