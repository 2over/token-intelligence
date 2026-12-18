package com.cover.mapper;

import com.cover.entity.LiquidityEvent;
import com.cover.entity.LiveScanProgress;
import com.cover.entity.PoolCreated;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public final class LiveScanMapper {
    private final PoolMapper pools = new PoolMapper();
    private final LiquidityMapper liquidity = new LiquidityMapper();

    public void initialize(Connection db) throws SQLException {
        pools.initialize(db);
        liquidity.initialize(db);
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_live_scan_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        start_block BIGINT NOT NULL, next_block BIGINT NOT NULL,
                        PRIMARY KEY (id), UNIQUE KEY uk_live_scan (chain_id, factory)
                    ) ENGINE=InnoDB
                    """);
        }
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_live_scan_progress", "uk_live_scan",
                "chain_id", "factory");
    }

    public LiveScanProgress getOrCreate(Connection db, long chainId, String factory, long start)
            throws SQLException {
        LiveScanProgress progress = find(db, chainId, factory);
        if (progress != null) return progress;
        if (start <= 0) {
            try (var query = db.prepareStatement("""
                    SELECT MAX(snapshot_block) FROM uniswap_v3_graph_import_progress
                    WHERE chain_id=? AND factory=? AND completed=true
                    """)) {
                query.setLong(1, chainId);
                query.setString(2, factory);
                try (var rows = query.executeQuery()) {
                    rows.next();
                    Long snapshot = rows.getObject(1, Long.class);
                    if (snapshot == null) throw new SQLException("No completed Graph snapshot for live monitoring");
                    start = snapshot + 1;
                }
            }
        }
        try (var insert = db.prepareStatement("""
                INSERT INTO uniswap_v3_live_scan_progress (chain_id, factory, start_block, next_block)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE id=uniswap_v3_live_scan_progress.id
                """)) {
            insert.setLong(1, chainId);
            insert.setString(2, factory);
            insert.setLong(3, start);
            insert.setLong(4, start);
            insert.executeUpdate();
        }
        return find(db, chainId, factory);
    }

    private LiveScanProgress find(Connection db, long chainId, String factory) throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT id, start_block, next_block FROM uniswap_v3_live_scan_progress
                WHERE chain_id=? AND factory=?
                """)) {
            query.setLong(1, chainId);
            query.setString(2, factory);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) return null;
                return new LiveScanProgress(rows.getLong("id"), chainId, factory,
                        rows.getLong("start_block"), rows.getLong("next_block"));
            }
        }
    }

    /** Creation logs, liquidity logs, catalog changes and the live cursor commit together. */
    public LiveScanProgress save(Connection db, LiveScanProgress progress, long next,
                                 List<PoolCreated> created, List<LiquidityEvent> events) throws SQLException {
        boolean autoCommit = db.getAutoCommit();
        db.setAutoCommit(false);
        try (var update = db.prepareStatement("""
                UPDATE uniswap_v3_live_scan_progress SET next_block=? WHERE id=? AND next_block=?
                """)) {
            pools.saveEvents(db, created);
            liquidity.saveEvents(db, events);
            update.setLong(1, next);
            update.setLong(2, progress.id());
            update.setLong(3, progress.nextBlock());
            if (update.executeUpdate() != 1) throw new SQLException("Live cursor changed by another process");
            db.commit();
            return new LiveScanProgress(progress.id(), progress.chainId(), progress.factory(), progress.startBlock(), next);
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(autoCommit);
        }
    }
}
