package com.roysitumorang.busify.repositories;

import com.roysitumorang.busify.helper.Log;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Brings the database schema up to date. Each step is a file {@code migrations/<version>_<description>.sql} in the
 * resources, one per table; the table {@code migrations} remembers which ones ran. All new steps share one
 * transaction: when one fails, none is applied.
 */
public final class Migrator {
    private static final String FOLDER = "/migrations";
    private static final Pattern FILE_NAME = Pattern.compile("(\\d+)_([a-z0-9_]+)\\.sql");
    /** Servers that start together migrate one after the other. */
    private static final long LOCK_ID = 7_305_813_212L;

    private final Database database;

    public Migrator(Database database) {
        this.database = database;
    }

    public record Migration(long version, String description, String sql) {
    }

    public record Status(long version, String description, boolean isApplied) {
    }

    /** Runs the migrations that didn't run yet, in version order, and returns how many there were. */
    public int migrate() {
        List<Migration> migrations = readFiles();
        return database.inTransaction(transaction -> {
            transaction.findAll(row -> true, "SELECT pg_advisory_xact_lock($1)::text", LOCK_ID);
            if (!hasTable(transaction)) {
                transaction.execute("""
                        CREATE TABLE migrations (
                            version bigint NOT NULL PRIMARY KEY
                            , description text NOT NULL
                            , migrated_at bigint NOT NULL
                        )""");
            }
            Set<Long> applied = findApplied(transaction);
            int count = 0;
            for (Migration migration : migrations) {
                if (applied.contains(migration.version())) {
                    continue;
                }
                Log.info("Migrator-migrate", "applying " + migration.version() + " " + migration.description());
                database.runScript(transaction, migration.sql());
                transaction.execute(
                        "INSERT INTO migrations (version, description, migrated_at) VALUES ($1, $2, $3)",
                        migration.version(), migration.description(), Instant.now());
                count++;
            }
            return count;
        });
    }

    /** Every migration in version order, and whether it ran. It changes nothing. */
    public List<Status> findStatuses() {
        Set<Long> applied = hasTable(database) ? findApplied(database) : Set.of();
        return readFiles().stream()
                .map(migration -> new Status(
                        migration.version(), migration.description(), applied.contains(migration.version())))
                .toList();
    }

    private static boolean hasTable(SqlSession session) {
        return session.findExactlyOne(
                row -> row.flag("found"), "SELECT to_regclass('migrations') IS NOT NULL AS found");
    }

    private static Set<Long> findApplied(SqlSession session) {
        return new HashSet<>(session.findAll(row -> row.number("version"), "SELECT version FROM migrations"));
    }

    /** Reads the migration files, from the source tree's build folder or from the jar. */
    static List<Migration> readFiles() {
        try {
            URI folder = Objects.requireNonNull(Migrator.class.getResource(FOLDER), "no migrations folder").toURI();
            if (folder.getScheme().equals("jar")) {
                try (FileSystem jar = FileSystems.newFileSystem(folder, Map.of())) {
                    return readFolder(jar.getPath(FOLDER));
                }
            }
            return readFolder(Path.of(folder));
        } catch (IOException | URISyntaxException exception) {
            throw new IllegalStateException("cannot read the migrations", exception);
        }
    }

    private static List<Migration> readFolder(Path folder) throws IOException {
        List<Migration> migrations = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                Matcher name = FILE_NAME.matcher(file.getFileName().toString());
                if (!name.matches()) {
                    throw new IllegalStateException("not a migration name: " + file.getFileName());
                }
                migrations.add(new Migration(
                        Long.parseLong(name.group(1)), name.group(2).replace('_', ' '), Files.readString(file)));
            }
        }
        migrations.sort(Comparator.comparingLong(Migration::version));
        return migrations;
    }
}
