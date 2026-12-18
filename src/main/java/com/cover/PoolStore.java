package com.cover;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

final class PoolStore {
    private PoolStore() {}

    static Connection open() throws IOException, SQLException {
        try (var input = PoolStore.class.getResourceAsStream("/application.yml")) {
            if (input == null) {
                throw new IOException("Missing src/main/resources/application.yml");
            }
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Object config = new Yaml(new SafeConstructor(options)).load(input);
            if (!(config instanceof Map<?, ?> settings) || !(settings.get("mysql") instanceof Map<?, ?> mysql)) {
                throw new IOException("application.yml must contain a mysql section");
            }
            return DriverManager.getConnection(mysqlSetting(mysql, "url"),
                    mysqlSetting(mysql, "username"), mysqlSetting(mysql, "password"));
        }
    }

    private static String mysqlSetting(Map<?, ?> mysql, String key) throws IOException {
        if (mysql.get(key) instanceof String value && !value.isBlank()) {
            return value;
        }
        throw new IOException("application.yml: mysql." + key + " must be a non-empty string");
    }

    static void initialize(Connection db) throws SQLException {
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_pool_created (
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        block_number BIGINT NOT NULL, block_hash CHAR(66) NOT NULL,
                        tx_hash CHAR(66) NOT NULL, log_index BIGINT NOT NULL,
                        token0 CHAR(42) NOT NULL, token1 CHAR(42) NOT NULL,
                        fee INT UNSIGNED NOT NULL, tick_spacing INT NOT NULL, pool CHAR(42) NOT NULL,
                        PRIMARY KEY (chain_id, tx_hash, log_index),
                        INDEX by_factory_block (chain_id, factory, block_number)
                    ) ENGINE=InnoDB
                    """);
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_scan_progress (
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        start_block BIGINT NOT NULL, next_block BIGINT NOT NULL,
                        PRIMARY KEY (chain_id, factory, start_block)
                    ) ENGINE=InnoDB
                    """);
        }
    }

    static long nextBlock(Connection db, long start) throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT next_block FROM uniswap_v3_scan_progress
                WHERE chain_id=? AND factory=? AND start_block=?
                """)) {
            query.setLong(1, Main.CHAIN_ID);
            query.setString(2, Main.FACTORY);
            query.setLong(3, start);
            try (var rows = query.executeQuery()) {
                return rows.next() ? rows.getLong(1) : start;
            }
        }
    }

    static void save(Connection db, long start, long next, List<PoolCreated> pools) throws SQLException {
        db.setAutoCommit(false);
        try (var insert = db.prepareStatement("""
                INSERT INTO uniswap_v3_pool_created
                (chain_id, factory, block_number, block_hash, tx_hash, log_index, token0, token1, fee, tick_spacing, pool)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE pool=uniswap_v3_pool_created.pool
                """);
             var checkpoint = db.prepareStatement("""
                INSERT INTO uniswap_v3_scan_progress (chain_id, factory, start_block, next_block)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE next_block=GREATEST(next_block, ?)
                """)) {
            for (PoolCreated p : pools) {
                insert.setLong(1, Main.CHAIN_ID);
                insert.setString(2, Main.FACTORY);
                insert.setLong(3, p.blockNumber());
                insert.setString(4, p.blockHash());
                insert.setString(5, p.txHash());
                insert.setLong(6, p.logIndex());
                insert.setString(7, p.token0());
                insert.setString(8, p.token1());
                insert.setInt(9, p.fee());
                insert.setInt(10, p.tickSpacing());
                insert.setString(11, p.pool());
                insert.addBatch();
            }
            if (!pools.isEmpty()) insert.executeBatch();
            checkpoint.setLong(1, Main.CHAIN_ID);
            checkpoint.setString(2, Main.FACTORY);
            checkpoint.setLong(3, start);
            checkpoint.setLong(4, next);
            checkpoint.setLong(5, next);
            checkpoint.executeUpdate();
            db.commit();
        } catch (SQLException e) {
            db.rollback();
            throw e;
        }
    }
}
