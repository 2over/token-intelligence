package com.cover.mapper;

import com.cover.entity.LiquidityEvent;
import com.cover.entity.LiquidityScanProgress;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** JDBC access to liquidity events, pool scan progress and the status view. */
public final class LiquidityMapper {
    public void initialize(Connection db) throws SQLException {
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_liquidity_events (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, pool CHAR(42) NOT NULL,
                        block_number BIGINT NOT NULL, block_hash CHAR(66) NOT NULL,
                        tx_hash CHAR(66) NOT NULL, log_index BIGINT NOT NULL,
                        event_type VARCHAR(4) NOT NULL, sender CHAR(42), owner CHAR(42) NOT NULL,
                        tick_lower INT NOT NULL, tick_upper INT NOT NULL,
                        liquidity DECIMAL(39,0) NOT NULL,
                        amount0 VARCHAR(78) NOT NULL, amount1 VARCHAR(78) NOT NULL,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_liquidity_log (chain_id, tx_hash, log_index),
                        INDEX by_pool_block (chain_id, pool, block_number)
                    ) ENGINE=InnoDB
                    """);
            ddl.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS uniswap_v3_liquidity_scan_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, pool CHAR(42) NOT NULL,
                        next_block BIGINT NOT NULL,
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_liquidity_scan (chain_id, pool)
                    ) ENGINE=InnoDB
                    """);
        }
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_liquidity_events", "uk_liquidity_log",
                "chain_id", "tx_hash", "log_index");
        SchemaMigration.ensureAutoIncrementId(db, "uniswap_v3_liquidity_scan_progress", "uk_liquidity_scan",
                "chain_id", "pool");
        try (var ddl = db.createStatement()) {
            ddl.executeUpdate("""
                    CREATE OR REPLACE VIEW uniswap_v3_pool_liquidity_status AS
                    SELECT p.chain_id, p.pool, p.token0, p.token1, p.fee,
                           p.created_block, s.next_block,
                           COALESCE(e.has_added_liquidity, 0) AS has_added_liquidity,
                           COALESCE(e.has_removed_liquidity, 0) AS has_removed_liquidity,
                           COALESCE(e.net_position_liquidity, 0) AS net_position_liquidity
                    FROM uniswap_v3_pool_catalog p
                    LEFT JOIN uniswap_v3_liquidity_scan_progress s
                        ON s.chain_id=p.chain_id AND s.pool=p.pool
                    LEFT JOIN (
                        SELECT chain_id, pool,
                               MAX(event_type='MINT' AND liquidity>0) AS has_added_liquidity,
                               MAX(event_type='BURN' AND liquidity>0) AS has_removed_liquidity,
                               SUM(CASE WHEN event_type='MINT' THEN liquidity ELSE -liquidity END)
                                   AS net_position_liquidity
                        FROM uniswap_v3_liquidity_events GROUP BY chain_id, pool
                    ) e ON e.chain_id=p.chain_id AND e.pool=p.pool
                    """);
        }
    }

    // Each pool begins at its creation block, even if it was stored by an earlier run.
    public List<LiquidityScanProgress> pending(Connection db, long chainId, String factory,
                                                long finalized) throws SQLException {
        try (var query = db.prepareStatement("""
                SELECT p.pool, MAX(s.id) AS id, COALESCE(MAX(s.next_block), MIN(p.created_block)) AS next_block
                FROM uniswap_v3_pool_catalog p
                LEFT JOIN uniswap_v3_liquidity_scan_progress s
                    ON s.chain_id=p.chain_id AND s.pool=p.pool
                WHERE p.chain_id=? AND p.factory=?
                GROUP BY p.pool HAVING next_block<=?
                ORDER BY (MAX(s.next_block) IS NOT NULL), next_block, p.pool LIMIT 20
                """)) {
            query.setLong(1, chainId);
            query.setString(2, factory);
            query.setLong(3, finalized);
            List<LiquidityScanProgress> pending = new ArrayList<>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    pending.add(new LiquidityScanProgress(rows.getObject("id", Long.class), chainId,
                            rows.getString("pool").toLowerCase(Locale.ROOT), rows.getLong("next_block")));
                }
            }
            return pending;
        }
    }

    public void save(Connection db, List<LiquidityScanProgress> progress, List<LiquidityEvent> events)
            throws SQLException {
        boolean autoCommit = db.getAutoCommit();
        db.setAutoCommit(false);
        try (var checkpoint = db.prepareStatement("""
                INSERT INTO uniswap_v3_liquidity_scan_progress (chain_id, pool, next_block)
                VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE next_block=GREATEST(next_block, ?)
                """)) {
            saveEvents(db, events);
            for (LiquidityScanProgress cursor : progress) {
                checkpoint.setLong(1, cursor.chainId());
                checkpoint.setString(2, cursor.pool());
                checkpoint.setLong(3, cursor.nextBlock());
                checkpoint.setLong(4, cursor.nextBlock());
                checkpoint.addBatch();
            }
            checkpoint.executeBatch();
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(autoCommit);
        }
    }

    /** Caller owns the transaction, including any scan checkpoint. */
    void saveEvents(Connection db, List<LiquidityEvent> events) throws SQLException {
        if (events.isEmpty()) return;
        try (var insert = db.prepareStatement("""
                INSERT INTO uniswap_v3_liquidity_events
                (chain_id, pool, block_number, block_hash, tx_hash, log_index, event_type,
                 sender, owner, tick_lower, tick_upper, liquidity, amount0, amount1)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE pool=uniswap_v3_liquidity_events.pool
                """)) {
            for (LiquidityEvent e : events) {
                insert.setLong(1, e.chainId());
                insert.setString(2, e.pool());
                insert.setLong(3, e.blockNumber());
                insert.setString(4, e.blockHash());
                insert.setString(5, e.txHash());
                insert.setLong(6, e.logIndex());
                insert.setString(7, e.eventType());
                insert.setString(8, e.sender());
                insert.setString(9, e.owner());
                insert.setInt(10, e.tickLower());
                insert.setInt(11, e.tickUpper());
                insert.setBigDecimal(12, new BigDecimal(e.liquidity()));
                // uint256 can require 78 digits, beyond MySQL DECIMAL's 65-digit limit.
                insert.setString(13, e.amount0().toString());
                insert.setString(14, e.amount1().toString());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }
}
