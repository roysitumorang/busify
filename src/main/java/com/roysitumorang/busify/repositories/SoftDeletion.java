package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.helper.ApplicationException;
import java.time.Instant;
import java.util.UUID;

/** Marks a row as deleted: it leaves every list, while old trips, bookings and payslips can still refer to it. */
final class SoftDeletion {
    private SoftDeletion() {
    }

    /** @param what the record's name in the error, when there is no such row: "bus" */
    static void delete(SqlSession session, String table, String what, UUID id, UUID deletedBy, Instant deletedAt) {
        int count = session.execute(
                "UPDATE " + table + " SET deleted_by = $1, deleted_at = $2 WHERE id = $3 AND deleted_at IS NULL",
                deletedBy, deletedAt, id);
        if (count == 0) {
            throw ApplicationException.notFound(what);
        }
    }
}
