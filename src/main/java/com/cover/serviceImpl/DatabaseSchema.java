package com.cover.serviceImpl;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.HashSet;
import org.apache.ibatis.jdbc.ScriptRunner;
import org.apache.ibatis.session.SqlSession;

/** DDL is maintained in resource scripts, while business SQL is in Mapper annotations. */
final class DatabaseSchema {
    private static boolean initialized;
    private DatabaseSchema() {}

    static synchronized void initialize(SqlSession session) throws SQLException {
        if (initialized) return;
        List<String> tables = List.of("uniswap_v3_pool_created", "uniswap_v3_scan_progress",
                "uniswap_v3_pool_catalog", "uniswap_v3_graph_import_progress", "uniswap_v3_liquidity_events",
                "uniswap_v3_liquidity_scan_progress", "uniswap_v3_live_scan_progress");
        // Old tables are migrated before schema.sql runs its catalog backfill and view creation.
        for (String table : tables) {
            try (var columns = session.getConnection().getMetaData().getColumns(
                    session.getConnection().getCatalog(), null, table, null)) {
                boolean exists = false;
                var fields = new HashSet<String>();
                while (columns.next()) {
                    exists = true;
                    fields.add(columns.getString("COLUMN_NAME").toLowerCase(java.util.Locale.ROOT));
                }
                if (exists && !fields.contains("id")) run(session, "/db/" + table + "-id.sql");
                if (exists && !fields.contains("create_time")) run(session, "/db/" + table + "-create_time.sql");
                if (exists && !fields.contains("update_time")) run(session, "/db/" + table + "-update_time.sql");
            }
        }
        run(session, "/db/schema.sql");
        boolean migrateUsdScale = false;
        try (var columns = session.getConnection().getMetaData().getColumns(
                session.getConnection().getCatalog(), null, "uniswap_v3_liquidity_valuation", null)) {
            while (columns.next()) {
                if (columns.getString("COLUMN_NAME").endsWith("_usd") && columns.getInt("DECIMAL_DIGITS") != 4) {
                    migrateUsdScale = true;
                }
            }
        }
        if (migrateUsdScale) run(session, "/db/liquidity-usd-scale.sql");
        session.commit(true);
        initialized = true;
    }

    private static void run(SqlSession session, String resource) throws SQLException {
        try (var input = DatabaseSchema.class.getResourceAsStream(resource)) {
            if (input == null) throw new SQLException("Missing database resource " + resource);
            ScriptRunner runner = new ScriptRunner(session.getConnection());
            runner.setLogWriter(null);
            runner.setStopOnError(true);
            runner.runScript(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new SQLException("Could not load " + resource, e);
        }
    }
}
