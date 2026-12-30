package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.helper.NanoTime;
import com.roysitumorang.busify.models.TextValue;
import io.vertx.core.Vertx;
import io.vertx.core.VertxOptions;
import io.vertx.pgclient.PgBuilder;
import io.vertx.pgclient.PgConnectOptions;
import io.vertx.pgclient.PgException;
import io.vertx.pgclient.pubsub.PgSubscriber;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.PoolOptions;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.RowSet;
import io.vertx.sqlclient.SqlClient;
import io.vertx.sqlclient.SqlConnection;
import io.vertx.sqlclient.Transaction;
import io.vertx.sqlclient.Tuple;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/**
 * The connection pool to PostgreSQL. The driver (Vert.x) speaks PostgreSQL's own protocol and answers with futures;
 * our requests run on virtual threads, where waiting for a future is cheap, so the code reads top to bottom.
 */
public final class Database implements SqlSession, AutoCloseable {
    private static final long QUERY_TIMEOUT_SECONDS = 30;
    /**
     * The driver only keeps statements shorter than this prepared. Its own limit is 2048, and PostgreSQL then plans a
     * longer one, such as the trip search, again for every request: more work than running it.
     */
    private static final int LONGEST_PREPARED_STATEMENT = 16_384;

    private final Vertx vertx;
    private final PgConnectOptions connectOptions;
    private final Pool pool;

    public Database(String url, int maxConnections) {
        this.vertx = Vertx.vertx(new VertxOptions().setEventLoopPoolSize(2));
        this.connectOptions = PgConnectOptions.fromUri(url)
                .setCachePreparedStatements(true)
                .setPreparedStatementCacheSqlLimit(LONGEST_PREPARED_STATEMENT)
                .addProperty("application_name", "busify");
        this.pool = PgBuilder.pool()
                .with(new PoolOptions()
                        .setMaxSize(maxConnections)
                        .setConnectionTimeout(10)
                        .setIdleTimeout(300))
                .connectingTo(connectOptions)
                .using(vertx)
                .build();
    }

    @Override
    public RowSet<Row> run(String sql, List<?> parameters) {
        return runOn(pool, sql, parameters);
    }

    /**
     * Runs {@code work} in one transaction: commits when it returns, rolls everything back when it throws.
     *
     * <p>Inside {@code work} use only the given session, never this Database: that would take a second connection
     * while holding the first, and enough requests doing so at once would wait for each other forever.
     */
    public <T> T inTransaction(Function<SqlSession, T> work) {
        SqlConnection connection = await(pool.getConnection());
        try {
            Transaction transaction = await(connection.begin());
            try {
                T response = work.apply((sql, parameters) -> runOn(connection, sql, parameters));
                await(transaction.commit());
                return response;
            } catch (RuntimeException exception) {
                rollback(transaction);
                throw exception;
            }
        } finally {
            connection.close();
        }
    }

    /** Runs several statements separated by semicolons, without parameters: for migrations. */
    void runScript(SqlSession session, String script) {
        session.run(script, null);
    }

    /** Calls {@code listener} whenever any server runs {@code NOTIFY channel}; connects again after a failure. */
    public AutoCloseable listen(String channel, Runnable listener) {
        PgSubscriber subscriber = PgSubscriber.subscriber(vertx, connectOptions);
        subscriber.reconnectPolicy(retries -> 1_000L);
        subscriber.channel(channel).handler(payload -> listener.run());
        await(subscriber.connect());
        return () -> await(subscriber.close());
    }

    @Override
    public void close() {
        await(pool.close());
        await(vertx.close());
    }

    private static void rollback(Transaction transaction) {
        try {
            await(transaction.rollback());
        } catch (RuntimeException exception) {
            // PostgreSQL rolls back by itself when the connection is gone
            Log.warning("Database-rollback", "ErrRollback", String.valueOf(exception.getMessage()));
        }
    }

    private static RowSet<Row> runOn(SqlClient client, String sql, List<?> parameters) {
        if (parameters == null) {
            return await(client.query(sql).execute());
        }
        List<Object> values = new ArrayList<>(parameters.size());
        for (Object parameter : parameters) {
            values.add(toDatabaseValue(parameter));
        }
        return await(client.preparedQuery(sql).execute(Tuple.from(values)));
    }

    static Object toDatabaseValue(Object value) {
        return switch (value) {
            case null -> null;
            case Instant time -> NanoTime.toNanos(time);
            case TextValue choice -> choice.value();
            case List<?> list when !list.isEmpty() && list.getFirst() instanceof UUID -> list.toArray(UUID[]::new);
            case List<?> list -> list.stream()
                    .map(item -> item instanceof TextValue choice ? choice.value() : String.valueOf(item))
                    .toArray(String[]::new);
            default -> value;
        };
    }

    private static <T> T await(io.vertx.core.Future<T> future) {
        try {
            return future.toCompletionStage().toCompletableFuture().get(QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof PgException databaseError) {
                throw ConstraintMessages.translate(databaseError);
            }
            throw new IllegalStateException("the database failed: " + exception.getCause().getMessage(), exception.getCause());
        } catch (TimeoutException exception) {
            throw new IllegalStateException("the database didn't answer in " + QUERY_TIMEOUT_SECONDS + " seconds", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for the database", exception);
        }
    }
}
