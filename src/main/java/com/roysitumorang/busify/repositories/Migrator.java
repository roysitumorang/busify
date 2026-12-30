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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Brings the database schema up to date, and back. Each step is a pair of files in the resources, one pair per table:
 * {@code migrations/<version>_<description>.up.sql} makes the change and {@code .down.sql} undoes it. The table
 * {@code migrations} remembers which ones ran. The steps of one run share one transaction: when one fails, none
 * happens.
 */
public final class Migrator {
    private static final String FOLDER = "/migrations";
    private static final Pattern FILE_NAME = Pattern.compile("(\\d+)_([a-z0-9_]+)\\.(up|down)\\.sql");
    /** Servers that start together migrate one after the other. */
    private static final long LOCK_ID = 7_305_813_212L;

    private final Database database;
    private final List<Migration> migrations;

    public Migrator(Database database) {
        this(database, readFiles());
    }

    /** For tests, which bring their own steps. */
    Migrator(Database database, List<Migration> migrations) {
        this.database = database;
        this.migrations = migrations;
    }

    public record Migration(long version, String description, String up, String down) {
    }

    /** {@code hasFiles} is false for a step that a newer version of the backend applied. */
    public record Status(long version, String description, boolean isApplied, boolean hasFiles) {
    }

    private record Applied(long version, String description) {
    }

    /** Runs the migrations that didn't run yet, in version order, and returns how many there were. */
    public int migrate() {
        return database.inTransaction(transaction -> {
            lock(transaction);
            if (!hasTable(transaction)) {
                transaction.execute("""
                        CREATE TABLE migrations (
                            version bigint NOT NULL PRIMARY KEY
                            , description text NOT NULL
                            , migrated_at bigint NOT NULL
                        )""");
            }
            Set<Long> applied = findApplied(transaction).keySet();
            int count = 0;
            for (Migration migration : migrations) {
                if (applied.contains(migration.version())) {
                    continue;
                }
                Log.info("Migrator-migrate", "applying " + migration.version() + " " + migration.description());
                database.runScript(transaction, migration.up());
                transaction.execute(
                        "INSERT INTO migrations (version, description, migrated_at) VALUES ($1, $2, $3)",
                        migration.version(), migration.description(), Instant.now());
                count++;
            }
            return count;
        });
    }

    /**
     * The last {@code count} applied migrations, the newest first: what {@link #migrateDown} would undo. It changes
     * nothing.
     */
    public List<Migration> findLastApplied(int count) {
        return hasTable(database) ? findLastApplied(database, count) : List.of();
    }

    /**
     * Undoes the given migrations, which {@link #findLastApplied} returned. Dropped tables lose their data. It refuses
     * when other migrations ran or were undone in the meantime, so that only what a person agreed to happens.
     */
    public void migrateDown(List<Migration> agreed) {
        database.inTransaction(transaction -> {
            lock(transaction);
            if (!findLastApplied(transaction, agreed.size()).equals(agreed)) {
                throw new IllegalStateException("the migrations changed in the meantime, please start again");
            }
            for (Migration migration : agreed) {
                Log.info("Migrator-migrateDown", "undoing " + migration.version() + " " + migration.description());
                database.runScript(transaction, migration.down());
                transaction.execute("DELETE FROM migrations WHERE version = $1", migration.version());
            }
            return null;
        });
    }

    private List<Migration> findLastApplied(SqlSession session, int count) {
        Map<Long, Migration> files = new HashMap<>();
        migrations.forEach(migration -> files.put(migration.version(), migration));
        List<Migration> last = new ArrayList<>();
        for (Applied applied : findApplied(session).descendingMap().values().stream().limit(count).toList()) {
            Migration migration = files.get(applied.version());
            if (migration == null) {
                throw new IllegalStateException("this version of the backend doesn't have the migration "
                        + applied.version() + " (" + applied.description()
                        + "): undo it with the newer version that applied it");
            }
            last.add(migration);
        }
        return last;
    }

    /** Every migration in version order, and whether it ran. It changes nothing. */
    public List<Status> findStatuses() {
        TreeMap<Long, Applied> applied = hasTable(database) ? findApplied(database) : new TreeMap<>();
        TreeMap<Long, Status> statuses = new TreeMap<>();
        applied.values().forEach(row ->
                statuses.put(row.version(), new Status(row.version(), row.description(), true, false)));
        migrations.forEach(migration -> statuses.put(migration.version(), new Status(
                migration.version(), migration.description(), applied.containsKey(migration.version()), true)));
        return List.copyOf(statuses.values());
    }

    private static void lock(SqlSession transaction) {
        transaction.findAll(row -> true, "SELECT pg_advisory_xact_lock($1)::text", LOCK_ID);
    }

    private static boolean hasTable(SqlSession session) {
        return session.findExactlyOne(
                row -> row.flag("found"), "SELECT to_regclass('migrations') IS NOT NULL AS found");
    }

    private static TreeMap<Long, Applied> findApplied(SqlSession session) {
        TreeMap<Long, Applied> applied = new TreeMap<>();
        session.findAll(
                row -> applied.put(row.number("version"), new Applied(row.number("version"), row.text("description"))),
                "SELECT version, description FROM migrations");
        return applied;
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
        Map<String, String> ups = new TreeMap<>();
        Map<String, String> downs = new TreeMap<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                Matcher name = FILE_NAME.matcher(file.getFileName().toString());
                if (!name.matches()) {
                    throw new IllegalStateException("not a migration name: " + file.getFileName());
                }
                Map<String, String> direction = name.group(3).equals("up") ? ups : downs;
                direction.put(name.group(1) + "_" + name.group(2), Files.readString(file));
            }
        }
        if (!ups.keySet().equals(downs.keySet())) {
            Set<String> alone = new TreeSet<>(ups.keySet());
            alone.addAll(downs.keySet());
            alone.removeIf(name -> ups.containsKey(name) && downs.containsKey(name));
            throw new IllegalStateException("a migration needs an .up.sql and a .down.sql: " + alone);
        }
        List<Migration> migrations = new ArrayList<>();
        ups.forEach((name, up) -> {
            int separator = name.indexOf('_');
            migrations.add(new Migration(
                    Long.parseLong(name.substring(0, separator)),
                    name.substring(separator + 1).replace('_', ' '),
                    up,
                    downs.get(name)));
        });
        migrations.sort(Comparator.comparingLong(Migration::version));
        return migrations;
    }
}
