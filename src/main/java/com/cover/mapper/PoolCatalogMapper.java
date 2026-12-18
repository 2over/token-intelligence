package com.cover.mapper;

import com.cover.entity.GraphImportProgress;
import com.cover.entity.PoolCatalog;
import com.cover.entity.PoolCreated;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;

public final class PoolCatalogMapper {
    public Map<String, Long> loadPoolHeights(Connection db, long chainId, String factory)
            throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT pool, created_block FROM uniswap_v3_pool_catalog WHERE chain_id=? AND factory=?
                """)) {
            query.setLong(1, chainId);
            query.setString(2, factory);
            Map<String, Long> pools = new HashMap<>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    pools.put(rows.getString("pool").toLowerCase(Locale.ROOT), rows.getLong("created_block"));
                }
            }
            return pools;
        }
    }
    public void initialize(Connection db) throws SQLException {
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_pool_catalog (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL, pool CHAR(42) NOT NULL,
                        token0 CHAR(42) NOT NULL, token1 CHAR(42) NOT NULL, fee INT UNSIGNED NOT NULL,
                        created_block BIGINT NOT NULL, tick_spacing INT NULL,
                        source VARCHAR(16) NOT NULL,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_pool_catalog (chain_id, factory, pool),
                        INDEX by_created_block (chain_id, factory, created_block)
                    ) ENGINE=InnoDB
                    """);
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_graph_import_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL, subgraph_id VARCHAR(128) NOT NULL,
                        deployment VARCHAR(128) NOT NULL, snapshot_block BIGINT NOT NULL,
                        snapshot_hash CHAR(66) NOT NULL, last_pool VARCHAR(42) NOT NULL,
                        loaded_count BIGINT NOT NULL, expected_count BIGINT NOT NULL,
                        completed BOOLEAN NOT NULL,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_graph_import (chain_id, factory, subgraph_id)
                    ) ENGINE=InnoDB
                    """);
        }
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_pool_catalog", "uk_pool_catalog",
                "chain_id", "factory", "pool");
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_graph_import_progress", "uk_graph_import",
                "chain_id", "factory", "subgraph_id");
        try (var ddl = db.createStatement()) {
            // Populate the catalog with creation logs stored by older versions.
            ddl.executeUpdate("""
                    INSERT INTO uniswap_v3_pool_catalog
                        (chain_id, factory, pool, token0, token1, fee, created_block, tick_spacing, source)
                    SELECT chain_id, factory, pool, token0, token1, fee, block_number, tick_spacing, 'CHAIN_LOG'
                    FROM uniswap_v3_pool_created
                    ON DUPLICATE KEY UPDATE source='CHAIN_LOG',
                        token0=uniswap_v3_pool_created.token0, token1=uniswap_v3_pool_created.token1,
                        fee=uniswap_v3_pool_created.fee,
                        tick_spacing=uniswap_v3_pool_created.tick_spacing,
                        created_block=uniswap_v3_pool_created.block_number
                    """);
        }
    }

    // Called inside the same transaction as the raw creation events and their checkpoint.
    void saveChainLogs(Connection db, List<PoolCreated> pools) throws SQLException {
        try (var stmt = db.prepareStatement("""
                INSERT INTO uniswap_v3_pool_catalog
                    (chain_id, factory, pool, token0, token1, fee, created_block, tick_spacing, source)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'CHAIN_LOG')
                ON DUPLICATE KEY UPDATE source='CHAIN_LOG', token0=?, token1=?, fee=?,
                    created_block=?, tick_spacing=?
                """)) {
            for (PoolCreated p : pools) {
                stmt.setLong(1, p.chainId());
                stmt.setString(2, p.factory());
                stmt.setString(3, p.pool());
                stmt.setString(4, p.token0());
                stmt.setString(5, p.token1());
                stmt.setInt(6, p.fee());
                stmt.setLong(7, p.blockNumber());
                stmt.setInt(8, p.tickSpacing());
                stmt.setString(9, p.token0());
                stmt.setString(10, p.token1());
                stmt.setInt(11, p.fee());
                stmt.setLong(12, p.blockNumber());
                stmt.setInt(13, p.tickSpacing());
                stmt.addBatch();
            }
            if (!pools.isEmpty()) stmt.executeBatch();
        }
    }

    public GraphImportProgress findProgress(Connection db, long chainId, String factory, String subgraphId)
            throws SQLException {
        try (var stmt = db.prepareStatement("""
                SELECT id, deployment, snapshot_block, snapshot_hash, last_pool, loaded_count, expected_count, completed
                FROM uniswap_v3_graph_import_progress WHERE chain_id=? AND factory=? AND subgraph_id=?
                """)) {
            setKey(stmt, chainId, factory, subgraphId);
            try (var rows = stmt.executeQuery()) {
                if (!rows.next()) return null;
                return new GraphImportProgress(rows.getLong("id"), chainId, factory, subgraphId,
                        rows.getString("deployment"), rows.getLong("snapshot_block"), rows.getString("snapshot_hash"),
                        rows.getString("last_pool"), rows.getLong("loaded_count"),
                        rows.getLong("expected_count"), rows.getBoolean("completed"));
            }
        }
    }

    public void begin(Connection db, GraphImportProgress p) throws SQLException {
        try (var stmt = db.prepareStatement("""
                INSERT INTO uniswap_v3_graph_import_progress
                    (chain_id, factory, subgraph_id, deployment, snapshot_block, snapshot_hash,
                     last_pool, loaded_count, expected_count, completed)
                VALUES (?, ?, ?, ?, ?, ?, '', 0, ?, false)
                ON DUPLICATE KEY UPDATE deployment=VALUES(deployment), snapshot_block=VALUES(snapshot_block),
                    snapshot_hash=VALUES(snapshot_hash), last_pool='', loaded_count=0,
                    expected_count=VALUES(expected_count), completed=false
                """)) {
            setKey(stmt, p.chainId(), p.factory(), p.subgraphId());
            stmt.setString(4, p.deployment());
            stmt.setLong(5, p.snapshotBlock());
            stmt.setString(6, p.snapshotHash());
            stmt.setLong(7, p.expectedCount());
            stmt.executeUpdate();
        }
    }

    public void savePage(Connection db, GraphImportProgress previous, GraphImportProgress next,
                         List<PoolCatalog> pools) throws SQLException {
        boolean autoCommit = db.getAutoCommit();
        db.setAutoCommit(false);
        try (var insert = db.prepareStatement("""
                INSERT INTO uniswap_v3_pool_catalog
                    (chain_id, factory, pool, token0, token1, fee, created_block, tick_spacing, source)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE pool=uniswap_v3_pool_catalog.pool
                """);
             var checkpoint = db.prepareStatement("""
                UPDATE uniswap_v3_graph_import_progress SET last_pool=?, loaded_count=?, completed=?
                WHERE chain_id=? AND factory=? AND subgraph_id=? AND snapshot_block=?
                    AND snapshot_hash=? AND deployment=? AND last_pool=? AND loaded_count=? AND completed=false
                """)) {
            for (PoolCatalog pool : pools) {
                insert.setLong(1, pool.chainId());
                insert.setString(2, pool.factory());
                insert.setString(3, pool.pool());
                insert.setString(4, pool.token0());
                insert.setString(5, pool.token1());
                insert.setInt(6, pool.fee());
                insert.setLong(7, pool.createdBlock());
                insert.setObject(8, pool.tickSpacing(), java.sql.Types.INTEGER);
                insert.setString(9, pool.source());
                insert.addBatch();
            }
            if (!pools.isEmpty()) insert.executeBatch();
            checkpoint.setString(1, next.lastPool());
            checkpoint.setLong(2, next.loadedCount());
            checkpoint.setBoolean(3, next.completed());
            checkpoint.setLong(4, previous.chainId());
            checkpoint.setString(5, previous.factory());
            checkpoint.setString(6, previous.subgraphId());
            checkpoint.setLong(7, previous.snapshotBlock());
            checkpoint.setString(8, previous.snapshotHash());
            checkpoint.setString(9, previous.deployment());
            checkpoint.setString(10, previous.lastPool());
            checkpoint.setLong(11, previous.loadedCount());
            if (checkpoint.executeUpdate() != 1) throw new SQLException("Graph import progress was changed by another process");
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(autoCommit);
        }
    }

    private void setKey(PreparedStatement stmt, long chainId, String factory, String subgraphId)
            throws SQLException {
        stmt.setLong(1, chainId);
        stmt.setString(2, factory);
        stmt.setString(3, subgraphId);
    }
}
