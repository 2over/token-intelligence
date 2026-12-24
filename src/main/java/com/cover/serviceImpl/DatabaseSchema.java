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
        boolean monitorConfigExists;
        try (var rows = session.getConnection().getMetaData().getTables(
                session.getConnection().getCatalog(), null, "v3_factory_monitor_config", new String[]{"TABLE"})) {
            monitorConfigExists = rows.next();
        }
        if (!monitorConfigExists) {
            run(session, "/db/factory-monitor-config.sql");
            run(session, "/db/factory-monitor-config-seed.sql");
        }
        List<String> tables = List.of("uniswap_v3_pool_created", "uniswap_v3_scan_progress",
                "uniswap_v3_pool_catalog", "uniswap_v3_graph_import_progress", "uniswap_v3_liquidity_events",
                "uniswap_v3_live_scan_progress",
                "uniswap_v3_liquidity_valuation");
        // Old tables are migrated before schema.sql runs its catalog backfill.
        for (String table : tables) {
            try (var columns = session.getConnection().getMetaData().getColumns(
                    session.getConnection().getCatalog(), null, table, null)) {
                boolean exists = false;
                var fields = new HashSet<String>();
                while (columns.next()) {
                    exists = true;
                    fields.add(columns.getString("COLUMN_NAME").toLowerCase(java.util.Locale.ROOT));
                }
                if (exists && !"uniswap_v3_liquidity_valuation".equals(table)) {
                    if (!fields.contains("id")) run(session, "/db/" + table + "-id.sql");
                    if (!fields.contains("create_time")) run(session, "/db/" + table + "-create_time.sql");
                    if (!fields.contains("update_time")) run(session, "/db/" + table + "-update_time.sql");
                }
                if (exists && !fields.contains("factory_name")) run(session, "/db/" + table + "-factory_name.sql");
            }
        }
        run(session, "/db/schema.sql");
        ensureIndex(session, "uniswap_v3_pool_catalog", "by_chain_pool", "/db/pool-catalog-chain-pool-index.sql");
        ensureIndex(session, "uniswap_v3_liquidity_valuation", "by_chain_valuation_retry",
                "/db/valuation-chain-retry-index.sql");
        ensureIndex(session, "uniswap_v3_liquidity_events", "by_chain_block_log", "/db/liquidity-chain-block-index.sql");
        boolean migrateUsdScale = false;
        var valuationFields = new HashSet<String>();
        try (var columns = session.getConnection().getMetaData().getColumns(
                session.getConnection().getCatalog(), null, "uniswap_v3_liquidity_valuation", null)) {
            while (columns.next()) {
                String field = columns.getString("COLUMN_NAME").toLowerCase(java.util.Locale.ROOT);
                valuationFields.add(field);
                if (field.endsWith("_usd") && columns.getInt("DECIMAL_DIGITS") != 4) {
                    migrateUsdScale = true;
                }
            }
        }
        if (migrateUsdScale) run(session, "/db/liquidity-usd-scale.sql");
        if (!valuationFields.contains("token0")) run(session, "/db/liquidity-valuation-token0.sql");
        if (!valuationFields.contains("token1")) run(session, "/db/liquidity-valuation-token1.sql");
        // Recover existing rows, including any written by the previous version before deployment.
        run(session, "/db/liquidity-valuation-token-backfill.sql");
        run(session, "/db/factory-name-backfill.sql");
        run(session, "/db/factory-name-views.sql");
        // The replacement view must be created before retiring the old per-pool cursor table.
        run(session, "/db/retire-liquidity-scan-progress.sql");
        session.commit(true);
        initialized = true;
    }

    private static void ensureIndex(SqlSession session, String table, String name, String resource) throws SQLException {
        var connection = session.getConnection();
        try (var indexes = connection.getMetaData().getIndexInfo(connection.getCatalog(), null, table, false, false)) {
            while (indexes.next()) {
                if (name.equalsIgnoreCase(indexes.getString("INDEX_NAME"))) return;
            }
        }
        run(session, resource);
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
