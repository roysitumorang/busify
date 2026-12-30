package com.roysitumorang.busify.cli;

import com.roysitumorang.busify.config.Environment;
import com.roysitumorang.busify.helper.NanoTime;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.Migrator;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** {@code migration run|down|status|new}. */
final class MigrationCommand {
    private static final Path FOLDER = Path.of("src/main/resources/migrations");

    private MigrationCommand() {
    }

    static void migrate() throws IOException {
        try (Database database = open()) {
            System.out.println(new Migrator(database).migrate() + " migrations applied");
        }
    }

    /**
     * Undoes the last migrations after a person agreed.
     *
     * @param count how many, "1" when they didn't say
     * @param isAgreed true with --yes, for scripts, which can't answer
     */
    static void migrateDown(String count, boolean isAgreed) throws IOException {
        if (!count.matches("[1-9]\\d{0,3}")) {
            throw new IllegalArgumentException("how many migrations to undo must be a whole number from 1: " + count);
        }
        try (Database database = open()) {
            Migrator migrator = new Migrator(database);
            List<Migrator.Migration> last = migrator.findLastApplied(Integer.parseInt(count));
            if (last.isEmpty()) {
                System.out.println("no migration to undo");
                return;
            }
            System.out.println("This undoes, and deletes the data of the tables it drops:");
            last.forEach(migration ->
                    System.out.println("  " + migration.version() + " " + migration.description()));
            if (!isAgreed && !isAnsweredYes()) {
                System.out.println("nothing changed");
                return;
            }
            migrator.migrateDown(last);
            System.out.println(last.size() + " migrations undone");
        }
    }

    private static boolean isAnsweredYes() throws IOException {
        System.out.print("Type yes to go on: ");
        System.out.flush();
        return "yes".equals(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine());
    }

    static void printStatuses() throws IOException {
        try (Database database = open()) {
            for (Migrator.Status status : new Migrator(database).findStatuses()) {
                System.out.printf(
                        "%-8s %d %s%s%n",
                        status.isApplied() ? "applied" : "waiting",
                        status.version(),
                        status.description(),
                        status.hasFiles() ? "" : " (by a newer version, which has its files)");
            }
        }
    }

    /** The version is the current time in nanoseconds, so that files of different branches don't clash. */
    static void create(String name) throws IOException {
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        String start = NanoTime.toNanos(Instant.now()) + "_" + slug;
        Path up = FOLDER.resolve(start + ".up.sql");
        Path down = FOLDER.resolve(start + ".down.sql");
        Files.writeString(up, "-- " + slug.replace('_', ' ') + "\n");
        Files.writeString(down, "-- undoes the .up.sql, also when that stopped halfway: DROP ... IF EXISTS\n");
        System.out.println(up);
        System.out.println(down);
    }

    private static Database open() throws IOException {
        return new Database(Environment.load().required("DB_URL"), 2);
    }
}
