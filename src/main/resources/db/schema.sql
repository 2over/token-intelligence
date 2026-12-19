CREATE TABLE IF NOT EXISTS uniswap_v3_pool_created (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        block_number BIGINT NOT NULL, block_hash CHAR(66) NOT NULL,
                        tx_hash CHAR(66) NOT NULL, log_index BIGINT NOT NULL,
                        token0 CHAR(42) NOT NULL, token1 CHAR(42) NOT NULL,
                        fee INT UNSIGNED NOT NULL, tick_spacing INT NOT NULL, pool CHAR(42) NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_pool_created_log (chain_id, tx_hash, log_index),
                        INDEX by_factory_block (chain_id, factory, block_number)
                    ) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS uniswap_v3_liquidity_valuation (
    id BIGINT NOT NULL AUTO_INCREMENT,
    chain_id BIGINT NOT NULL,
    tx_hash CHAR(66) NOT NULL,
    log_index BIGINT NOT NULL,
    event_timestamp BIGINT NULL,
    price0_usd DECIMAL(65,4) NULL,
    price1_usd DECIMAL(65,4) NULL,
    amount0_usd DECIMAL(65,4) NULL,
    amount1_usd DECIMAL(65,4) NULL,
    total_usd DECIMAL(65,4) NULL,
    status VARCHAR(16) NOT NULL,
    price_data JSON NULL,
    message VARCHAR(500) NOT NULL,
    next_retry_time DATETIME(3) NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_liquidity_valuation (chain_id, tx_hash, log_index),
    INDEX by_valuation_retry (status, next_retry_time)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS uniswap_v3_scan_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        start_block BIGINT NOT NULL, next_block BIGINT NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_factory_scan (chain_id, factory, start_block)
                    ) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS uniswap_v3_pool_catalog (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL, pool CHAR(42) NOT NULL,
                        token0 CHAR(42) NOT NULL, token1 CHAR(42) NOT NULL, fee INT UNSIGNED NOT NULL,
                        created_block BIGINT NOT NULL, tick_spacing INT NULL,
                        source VARCHAR(16) NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_pool_catalog (chain_id, factory, pool),
                        INDEX by_created_block (chain_id, factory, created_block)
                    ) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS uniswap_v3_graph_import_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL, subgraph_id VARCHAR(128) NOT NULL,
                        deployment VARCHAR(128) NOT NULL, snapshot_block BIGINT NOT NULL,
                        snapshot_hash CHAR(66) NOT NULL, last_pool VARCHAR(42) NOT NULL,
                        loaded_count BIGINT NOT NULL, expected_count BIGINT NOT NULL,
                        completed BOOLEAN NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_graph_import (chain_id, factory, subgraph_id)
                    ) ENGINE=InnoDB;

INSERT INTO uniswap_v3_pool_catalog
                        (chain_id, factory, pool, token0, token1, fee, created_block, tick_spacing, source)
                    SELECT chain_id, factory, pool, token0, token1, fee, block_number, tick_spacing, 'CHAIN_LOG'
                    FROM uniswap_v3_pool_created
                    ON DUPLICATE KEY UPDATE source='CHAIN_LOG',
                        token0=uniswap_v3_pool_created.token0, token1=uniswap_v3_pool_created.token1,
                        fee=uniswap_v3_pool_created.fee,
                        tick_spacing=uniswap_v3_pool_created.tick_spacing,
                        created_block=uniswap_v3_pool_created.block_number;

CREATE TABLE IF NOT EXISTS uniswap_v3_liquidity_events (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, pool CHAR(42) NOT NULL,
                        block_number BIGINT NOT NULL, block_hash CHAR(66) NOT NULL,
                        tx_hash CHAR(66) NOT NULL, log_index BIGINT NOT NULL,
                        event_type VARCHAR(4) NOT NULL, sender CHAR(42), owner CHAR(42) NOT NULL,
                        tick_lower INT NOT NULL, tick_upper INT NOT NULL,
                        liquidity DECIMAL(39,0) NOT NULL,
                        amount0 VARCHAR(78) NOT NULL, amount1 VARCHAR(78) NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_liquidity_log (chain_id, tx_hash, log_index),
                        INDEX by_pool_block (chain_id, pool, block_number)
                    ) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS uniswap_v3_liquidity_scan_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, pool CHAR(42) NOT NULL,
                        next_block BIGINT NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id),
                        UNIQUE KEY uk_liquidity_scan (chain_id, pool)
                    ) ENGINE=InnoDB;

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
                    ) e ON e.chain_id=p.chain_id AND e.pool=p.pool;

CREATE TABLE IF NOT EXISTS uniswap_v3_live_scan_progress (
                        id BIGINT NOT NULL AUTO_INCREMENT,
                        chain_id BIGINT NOT NULL, factory CHAR(42) NOT NULL,
                        start_block BIGINT NOT NULL, next_block BIGINT NOT NULL,
                        create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                        update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
                        PRIMARY KEY (id), UNIQUE KEY uk_live_scan (chain_id, factory)
                    ) ENGINE=InnoDB;

CREATE OR REPLACE VIEW uniswap_v3_liquidity_usd_details AS
SELECT e.id, e.chain_id, e.pool, e.event_type, e.block_number, e.tx_hash, e.log_index,
       e.liquidity, e.amount0, e.amount1, p.token0, p.token1, v.event_timestamp,
       v.price0_usd, v.price1_usd, v.amount0_usd, v.amount1_usd, v.total_usd,
       COALESCE(v.status, 'WAITING') AS valuation_status, v.message, v.price_data,
       e.create_time, e.update_time
FROM uniswap_v3_liquidity_events e
JOIN uniswap_v3_pool_catalog p ON p.chain_id=e.chain_id AND p.pool=e.pool
LEFT JOIN uniswap_v3_liquidity_valuation v
  ON v.chain_id=e.chain_id AND v.tx_hash=e.tx_hash AND v.log_index=e.log_index;
