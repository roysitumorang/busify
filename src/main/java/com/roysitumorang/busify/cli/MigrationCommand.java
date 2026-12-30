package com.roysitumorang.busify.cli;

import com.roysitumorang.busify.config.Environment;
import com.roysitumorang.busify.helper.NanoTime;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.Migrator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;

/** {@code migration run|status|new}. */
final class MigrationCommand {
    private static final Path FOLDER = Path.of("src/main/resources/migrations");

    private MigrationCommand() {
    }

    static void migrate() throws IOException {
        try (Database database = open()) {
            System.out.println(new Migrator(database).migrate() + " migrations applied");
        }
    }

    static void printStatuses() throws IOException {
        try (Database database = open()) {
            for (Migrator.Status status : new Migrator(database).findStatuses()) {
                System.out.printf(
                        "%-8s %d %s%n", status.isApplied() ? "applied" : "waiting", status.version(), status.description());
            }
        }
    }

    /** The version is the current time in nanoseconds, so that files of different branches don't clash. */
    static void create(String name) throws IOException {
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        Path file = FOLDER.resolve(NanoTime.toNanos(Instant.now()) + "_" + slug + ".sql");
        Files.writeString(file, "-- " + slug.replace('_', ' ') + "\n");
        System.out.println(file);
    }

    private static Database open() throws IOException {
        return new Database(Environment.load().required("DB_URL"), 2);
    }
}
