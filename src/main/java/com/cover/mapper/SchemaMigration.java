package com.cover.mapper;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Migrates existing tables while preserving the original business key. */
final class SchemaMigration {
    private SchemaMigration() {}

    static void ensureAutoIncrementId(Connection db, String table, String uniqueName, String... businessKey)
            throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT COLUMN_KEY, EXTRA FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND COLUMN_NAME='id'
                """)) {
            query.setString(1, table);
            try (var columns = query.executeQuery()) {
                if (columns.next()) {
                    if (!"PRI".equals(columns.getString(1)) || !columns.getString(2).contains("auto_increment")
                            || !indexColumns(db, table, "PRIMARY").equals(List.of("id"))
                            || !indexColumns(db, table, uniqueName).equals(List.of(businessKey))) {
                        throw new SQLException("Unexpected id or unique key definition in " + table);
                    }
                    return;
                }
            }
        }
        if (!indexColumns(db, table, "PRIMARY").equals(List.of(businessKey))) {
            throw new SQLException("Unexpected original primary key in " + table);
        }
        // These identifiers are supplied by the application's fixed table definitions.
        String columns = String.join(", ", businessKey);
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("ALTER TABLE " + table
                    + " ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST,"
                    + " DROP PRIMARY KEY, ADD PRIMARY KEY (id),"
                    + " ADD UNIQUE KEY " + uniqueName + " (" + columns + ")");
        }
    }

    private static List<String> indexColumns(Connection db, String table, String index) throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT COLUMN_NAME FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND INDEX_NAME=? AND NON_UNIQUE=0
                ORDER BY SEQ_IN_INDEX
                """)) {
            query.setString(1, table);
            query.setString(2, index);
            List<String> columns = new ArrayList<>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) columns.add(rows.getString(1));
            }
            return columns;
        }
    }
}
