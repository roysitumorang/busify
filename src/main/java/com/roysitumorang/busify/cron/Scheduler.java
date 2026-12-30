package com.roysitumorang.busify.cron;

import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.helper.Log;
import com.roysitumorang.busify.repositories.Database;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Runs the regular tasks. With several servers, one of them runs a task at a time. */
public final class Scheduler implements AutoCloseable {
    private static final int LOCK_ID = 730_581_321;

    private final Database database;
    private final CompanyClock clock;
    private final ScheduledThreadPoolExecutor executor =
            new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name("scheduler").factory());

    public Scheduler(Database database, CompanyClock clock) {
        this.database = database;
        this.clock = clock;
        // a stop doesn't wait for tomorrow's tasks
        this.executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    /** Runs {@code task} now and then every {@code interval}. */
    public Scheduler every(Duration interval, String name, Runnable task) {
        executor.scheduleWithFixedDelay(() -> runOnce(name, task), 0, interval.toMillis(), TimeUnit.MILLISECONDS);
        return this;
    }

    /** Runs {@code task} every day at {@code time}, company time. */
    public Scheduler daily(LocalTime time, String name, Runnable task) {
        executor.schedule(
                () -> {
                    runOnce(name, task);
                    daily(time, name, task);
                },
                untilNext(time, clock).toMillis(),
                TimeUnit.MILLISECONDS);
        return this;
    }

    static Duration untilNext(LocalTime time, CompanyClock clock) {
        Instant now = clock.now();
        Instant next = clock.at(clock.today(), time);
        if (!next.isAfter(now)) {
            next = clock.at(clock.today().plusDays(1), time);
        }
        return Duration.between(now, next);
    }

    private void runOnce(String name, Runnable task) {
        try {
            database.inTransaction(transaction -> {
                boolean isLocked = transaction.findExactlyOne(
                        row -> row.flag("locked"),
                        "SELECT pg_try_advisory_xact_lock($1, hashtext($2)) AS locked", LOCK_ID, name);
                if (isLocked) {
                    task.run();
                }
                return null;
            });
        } catch (RuntimeException exception) {
            Log.error("Scheduler-runOnce", "ErrRun " + name, exception);
        }
    }

    /** Starts nothing new and waits for the running task. */
    @Override
    public void close() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(20, TimeUnit.SECONDS);
    }
}
