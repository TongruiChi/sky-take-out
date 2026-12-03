package com.sky.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "SKY_SCHEMA_SMOKE", matches = "true")
class SchemaMigrationTest {
    @Test
    void migrateFreshAndAdoptEquivalentLegacySchemaWithoutChangingRows() throws Exception {
        String fresh = url("SKY_SCHEMA_FRESH_URL", "sky_migrate_fresh");
        String legacy = url("SKY_SCHEMA_LEGACY_URL", "sky_migrate_legacy");
        String user = required("SKY_SCHEMA_USER");
        String password = required("SKY_SCHEMA_PASSWORD");
        Flyway newDb = flyway(fresh, user, password);
        Flyway oldDb = flyway(legacy, user, password);

        try (Connection f = DriverManager.getConnection(fresh, user, password);
             Connection l = DriverManager.getConnection(legacy, user, password)) {
            assertEquals(0, count(f, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()"));
            assertEquals(11, count(l, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()"));
            int originalCategories = count(l, "SELECT COUNT(*) FROM category");
            assertTrue(originalCategories > 0, "legacy fixture must contain pre-existing rows");

            assertEquals(1, newDb.migrate().migrationsExecuted);
            newDb.validate();
            assertEquals(0, newDb.migrate().migrationsExecuted);
            assertEquals(schemaSignature(f), schemaSignature(l));

            // Explicit acknowledgement only after the old schema matches V1.
            oldDb.baseline();
            assertEquals(0, oldDb.migrate().migrationsExecuted);
            oldDb.validate();
            assertEquals(originalCategories, count(l, "SELECT COUNT(*) FROM category"));
            assertEquals(1, count(l, "SELECT COUNT(*) FROM flyway_schema_history WHERE version='1' AND type='BASELINE' AND success=1"));
            // Verify that upgrading the adopted database adds only the checkout slice.
            var legacyV2 = Flyway.configure().dataSource(legacy, user, password)
                    .target("2").baselineOnMigrate(false).cleanDisabled(true).load();
            assertEquals(1, legacyV2.migrate().migrationsExecuted);
            legacyV2.validate();
            assertEquals(0, legacyV2.migrate().migrationsExecuted);
            assertEquals(originalCategories, count(l, "SELECT COUNT(*) FROM category"));
            assertEquals(3, count(l, "SELECT COUNT(*) FROM information_schema.tables"
                    + " WHERE table_schema=DATABASE() AND LEFT(table_name, 9)='skytrade_'"));
        }
    }

    private static Flyway flyway(String url, String user, String password) {
        return Flyway.configure().dataSource(url, user, password)
                .target("1").baselineVersion("1").baselineOnMigrate(false).cleanDisabled(true).load();
    }

    private static String required(String name) {
        String v = System.getenv(name);
        assertNotNull(v, name + " must be set");
        assertFalse(v.isBlank(), name + " must not be empty");
        return v;
    }

    private static String url(String name, String testSchema) {
        String value = required(name);
        assertTrue(value.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/" + testSchema
                + "(\\?[A-Za-z0-9=&_-]+)?"), "use only a dedicated loopback test schema: " + testSchema);
        return value;
    }

    private static int count(Connection conn, String sql) throws SQLException {
        try (var st = conn.createStatement(); var rs = st.executeQuery(sql)) {
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }

    private static List<String> schemaSignature(Connection conn) throws SQLException {
        var values = new ArrayList<String>();
        snapshot(conn, values, """
                SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE,
                       COALESCE(COLUMN_DEFAULT,'<null>'), EXTRA, COALESCE(COLLATION_NAME,'<none>')
                  FROM information_schema.columns
                 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME <> 'flyway_schema_history'
                 ORDER BY TABLE_NAME, ORDINAL_POSITION
                """);
        snapshot(conn, values, """
                SELECT TABLE_NAME, INDEX_NAME, NON_UNIQUE, SEQ_IN_INDEX, COLUMN_NAME, COALESCE(SUB_PART,0)
                  FROM information_schema.statistics
                 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME <> 'flyway_schema_history'
                 ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX
                """);
        return values;
    }

    private static void snapshot(Connection conn, List<String> out, String sql) throws SQLException {
        try (var st = conn.createStatement(); var rs = st.executeQuery(sql)) {
            int columns = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                var row = new ArrayList<String>(columns);
                for (int i = 1; i <= columns; i++) row.add(String.valueOf(rs.getString(i)));
                out.add(String.join("\t", row));
            }
        }
    }
}
