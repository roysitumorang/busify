package com.roysitumorang.busify.repositories;

import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.RowSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Runs SQL. {@link Database} runs each statement on its own; inside {@link Database#inTransaction} every statement
 * belongs to one transaction. Repositories take a SqlSession, so the service decides which one it is.
 *
 * <p>Parameters are $1, $2, ... Times go in as {@link Instant} (stored as bigint nanoseconds), enums as
 * {@link TextValue}, lists as {@code List} (compared with {@code = ANY($n)}).
 */
public interface SqlSession {
    RowSet<Row> run(String sql, List<?> parameters);

    /** Runs an INSERT, UPDATE or DELETE and returns how many rows it changed. */
    default int execute(String sql, Object... parameters) {
        return run(sql, Arrays.asList(parameters)).rowCount();
    }

    /** Returns every row of the query, mapped. */
    default <T> List<T> findAll(Function<ResultRow, T> mapper, String sql, Object... parameters) {
        List<T> response = new ArrayList<>();
        for (Row row : run(sql, Arrays.asList(parameters))) {
            response.add(mapper.apply(new ResultRow(row)));
        }
        return response;
    }

    /** Returns the first row of the query, mapped, or empty when there is none. */
    default <T> Optional<T> findOne(Function<ResultRow, T> mapper, String sql, Object... parameters) {
        return findAll(mapper, sql, parameters).stream().findFirst();
    }

    /** For queries that always answer one row, such as INSERT ... RETURNING. */
    default <T> T findExactlyOne(Function<ResultRow, T> mapper, String sql, Object... parameters) {
        return findOne(mapper, sql, parameters).orElseThrow(() -> new IllegalStateException("no row: " + sql));
    }
}
