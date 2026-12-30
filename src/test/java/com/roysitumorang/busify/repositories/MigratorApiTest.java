package com.roysitumorang.busify.repositories;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Migrations up and down, on a database of its own next to the test database. */
@Tag("api")
class MigratorApiTest {
    private static final String TEST_DATABASE_URL = Objects.requireNonNullElse(
            System.getenv("TEST_DB_URL"), "postgresql://busify:busify@localhost:5432/busify_test");
    private static final String NAME = "busify_test_migrations";

    private Database database;

    @BeforeEach
    void createEmptyDatabase() {
        try (Database server = new Database(TEST_DATABASE_URL, 1)) {
            server.run("DROP DATABASE IF EXISTS " + NAME, null);
            server.run("CREATE DATABASE " + NAME, null);
        }
        database = new Database(TEST_DATABASE_URL.replaceFirst("/[^/]+$", "/" + NAME), 2);
    }

    @AfterEach
    void dropDatabase() {
        database.close();
        try (Database server = new Database(TEST_DATABASE_URL, 1)) {
            server.run("DROP DATABASE IF EXISTS " + NAME + " WITH (FORCE)", null);
        }
    }

    /** Every table, column, constraint, index and collation, as text to compare. */
    private List<String> readSchema() {
        return database.findAll(row -> row.text("line"), """
                SELECT 'column ' || attrelid::regclass || '.' || attname || ' ' || format_type(atttypid, atttypmod)
                    || ' not null ' || attnotnull || ' identity ' || attidentity::text || ' generated ' || attgenerated::text
                    || ' collation ' || attcollation::regcollation
                    || ' default ' || coalesce(pg_get_expr(adbin, adrelid), '') AS line
                FROM pg_attribute
                JOIN pg_class ON pg_class.oid = attrelid
                LEFT JOIN pg_attrdef ON adrelid = attrelid AND adnum = attnum
                WHERE relnamespace = 'public'::regnamespace AND relkind = 'r' AND attnum > 0 AND NOT attisdropped
                UNION ALL
                SELECT 'constraint ' || conrelid::regclass || '.' || conname || ' ' || pg_get_constraintdef(oid)
                FROM pg_constraint
                WHERE connamespace = 'public'::regnamespace AND conrelid <> 0
                UNION ALL
                SELECT 'index ' || indexdef FROM pg_indexes WHERE schemaname = 'public'
                UNION ALL
                SELECT 'collation ' || collname FROM pg_collation WHERE collnamespace = 'public'::regnamespace
                ORDER BY line""");
    }

    @Test
    @DisplayName("each down brings back exactly the schema from before its up, and can run twice")
    void everyDownUndoesItsUp() {
        List<Migrator.Migration> migrations = Migrator.readFiles();
        new Migrator(database, List.of()).migrate();
        // the schema before each migration
        List<List<String>> before = new ArrayList<>();
        for (int count = 1; count <= migrations.size(); count++) {
            before.add(readSchema());
            assertEquals(1, new Migrator(database, migrations.subList(0, count)).migrate());
        }
        Migrator migrator = new Migrator(database);
        List<String> complete = readSchema();
        for (int index = migrations.size() - 1; index >= 0; index--) {
            Migrator.Migration migration = migrations.get(index);
            migrator.migrateDown(migrator.findLastApplied(1));
            assertEquals(before.get(index), readSchema(), "after undoing " + migration.description());
            // a database without transactions for schema changes, such as MariaDB, can leave a migration half done:
            // its down must not mind that something isn't there
            database.run(migration.down(), null);
            assertEquals(before.get(index), readSchema(), "after undoing twice " + migration.description());
        }
        assertEquals(migrations.size(), migrator.migrate());
        assertEquals(complete, readSchema());
    }

    private static Migrator.Migration step(long version, String up, String down) {
        return new Migrator.Migration(version, "step " + version, up, down);
    }

    @Test
    @DisplayName("several at once are undone newest first, all or none")
    void downIsAllOrNone() {
        Migrator migrator = new Migrator(database, List.of(
                step(1, "CREATE TABLE a (id integer PRIMARY KEY)", "DROP TABLE missing"),
                step(2, "CREATE TABLE b (id integer REFERENCES a (id))", "DROP TABLE b"),
                step(3, "CREATE TABLE c (id integer)", "DROP TABLE c")));
        assertEquals(3, migrator.migrate());
        List<String> complete = readSchema();
        List<Migrator.Migration> all = migrator.findLastApplied(100);
        assertEquals(List.of(3L, 2L, 1L), all.stream().map(Migrator.Migration::version).toList());
        assertThrows(IllegalStateException.class, () -> migrator.migrateDown(all));
        assertEquals(complete, readSchema());
        assertTrue(migrator.findStatuses().stream().allMatch(Migrator.Status::isApplied));

        migrator.migrateDown(migrator.findLastApplied(2));
        assertEquals(List.of(true, false, false),
                migrator.findStatuses().stream().map(Migrator.Status::isApplied).toList());
        // what was agreed to before isn't what would happen now
        assertThrows(IllegalStateException.class, () -> migrator.migrateDown(all));
        assertEquals(2, migrator.migrate());
        assertEquals(complete, readSchema());
    }

    @Test
    @DisplayName("an up that fails leaves nothing behind")
    void upIsAllOrNone() {
        Migrator migrator = new Migrator(database, List.of(
                step(1, "CREATE TABLE a (id integer)", "DROP TABLE a"),
                step(2, "CREATE TABLE b (id integer); SELECT nonsense", "DROP TABLE b")));
        assertThrows(IllegalStateException.class, migrator::migrate);
        assertEquals(List.of(), readSchema());
        assertEquals(List.of(), migrator.findLastApplied(1));
    }

    @Test
    @DisplayName("a migration of a newer version is shown, but not undone without its files")
    void newerMigrationsStay() {
        List<Migrator.Migration> newer = List.of(
                step(1, "CREATE TABLE a (id integer)", "DROP TABLE a"),
                step(2, "CREATE TABLE b (id integer)", "DROP TABLE b"));
        new Migrator(database, newer).migrate();
        Migrator older = new Migrator(database, newer.subList(0, 1));
        assertEquals(0, older.migrate());
        assertFalse(older.findStatuses().getLast().hasFiles());
        String message = assertThrows(IllegalStateException.class, () -> older.findLastApplied(1)).getMessage();
        assertTrue(message.contains("doesn't have the migration 2 (step 2)"), message);
    }
}
