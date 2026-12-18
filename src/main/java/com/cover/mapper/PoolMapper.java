package com.cover.mapper;

import com.cover.entity.FactoryScanProgress;
import com.cover.entity.PoolCreated;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** JDBC access to pool creation events and factory scan progress. */
public final class PoolMapper {
    private final PoolCatalogMapper catalog = new PoolCatalogMapper();

    public void initialize(Connection db) throws SQLException {
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_pool_created (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        block_number BIGINT NOT NULL, block_hash CHAR(66) NOT NULL,
                        tx_hash CHAR(66) NOT NULL, log_index BIGINT NOT NULL,
                        token0 CHAR(42) NOT NULL, token1 CHAR(42) NOT NULL,
                        fee INT UNSIGNED NOT NULL, tick_spacing INT NOT NULL, pool CHAR(42) NOT NULL,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_pool_created_log (chain_id, tx_hash, log_index),
                        INDEX by_factory_block (chain_id, factory, block_number)
                    ) ENGINE=InnoDB
                    """);
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_scan_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        start_block BIGINT NOT NULL, next_block BIGINT NOT NULL,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_factory_scan (chain_id, factory, start_block)
                    ) ENGINE=InnoDB
                    """);
        }
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_pool_created", "uk_pool_created_log",
                "chain_id", "tx_hash", "log_index");
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_scan_progress", "uk_factory_scan",
                "chain_id", "factory", "start_block");
        catalog.initialize(db);
    }

    public FactoryScanProgress findProgress(Connection db, long chainId, String factory, long start)
            throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT id, next_block FROM uniswap_v3_scan_progress
                WHERE chain_id=? AND factory=? AND start_block=?
                """)) {
            query.setLong(1, chainId);
            query.setString(2, factory);
            query.setLong(3, start);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) return new FactoryScanProgress(null, chainId, factory, start, start);
                return new FactoryScanProgress(rows.getLong("id"), chainId, factory, start, rows.getLong("next_block"));
            }
        }
    }

    public void save(Connection db, FactoryScanProgress progress, List<PoolCreated> pools)
            throws SQLException {
        boolean autoCommit = db.getAutoCommit();
        db.setAutoCommit(false);
        try (var checkpoint = db.prepareStatement("""
                INSERT INTO uniswap_v3_scan_progress (chain_id, factory, start_block, next_block)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE next_block=GREATEST(next_block, ?)
                """)) {
            saveEvents(db, pools);
            checkpoint.setLong(1, progress.chainId());
            checkpoint.setString(2, progress.factory());
            checkpoint.setLong(3, progress.startBlock());
            checkpoint.setLong(4, progress.nextBlock());
            checkpoint.setLong(5, progress.nextBlock());
            checkpoint.executeUpdate();
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(autoCommit);
        }
    }

    /** Caller owns the transaction, including any scan checkpoint. */
    void saveEvents(Connection db, List<PoolCreated> pools) throws SQLException {
        if (pools.isEmpty()) return;
        try (var insert = db.prepareStatement("""
                INSERT INTO uniswap_v3_pool_created
                (chain_id, factory, block_number, block_hash, tx_hash, log_index, token0, token1, fee, tick_spacing, pool)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE pool=uniswap_v3_pool_created.pool
                """)) {
            for (PoolCreated p : pools) {
                insert.setLong(1, p.chainId());
                insert.setString(2, p.factory());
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
            insert.executeBatch();
            catalog.saveChainLogs(db, pools);
        }
    }
}
