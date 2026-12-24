CREATE OR REPLACE VIEW uniswap_v3_pool_liquidity_status AS
                    SELECT p.chain_id, p.pool, p.token0, p.token1, p.fee,
                           p.created_block, s.next_block,
                           COALESCE(e.has_added_liquidity, 0) AS has_added_liquidity,
                           COALESCE(e.has_removed_liquidity, 0) AS has_removed_liquidity,
                           COALESCE(e.net_position_liquidity, 0) AS net_position_liquidity,
                           COALESCE(NULLIF(c.dex_name, ''), p.factory_name, p.factory) AS factory_name
                    FROM uniswap_v3_pool_catalog p
                    LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
                    LEFT JOIN uniswap_v3_live_scan_progress s
                        ON s.chain_id=p.chain_id AND s.factory=p.factory
                    LEFT JOIN (
                        SELECT chain_id, pool,
                               MAX(event_type='MINT' AND liquidity>0) AS has_added_liquidity,
                               MAX(event_type='BURN' AND liquidity>0) AS has_removed_liquidity,
                               SUM(CASE WHEN event_type='MINT' THEN liquidity ELSE -liquidity END)
                                   AS net_position_liquidity
                        FROM uniswap_v3_liquidity_events GROUP BY chain_id, pool
                    ) e ON e.chain_id=p.chain_id AND e.pool=p.pool;

CREATE OR REPLACE VIEW uniswap_v3_liquidity_usd_details AS
SELECT e.id, e.chain_id, e.pool, e.event_type, e.block_number, e.tx_hash, e.log_index,
       e.liquidity, e.amount0, e.amount1, p.token0, p.token1, v.event_timestamp,
       v.price0_usd, v.price1_usd, v.amount0_usd, v.amount1_usd, v.total_usd,
       COALESCE(v.status, 'WAITING') AS valuation_status, v.message, v.price_data,
       e.create_time, e.update_time,
       COALESCE(NULLIF(c.dex_name, ''), p.factory_name, p.factory) AS factory_name
FROM uniswap_v3_liquidity_events e
JOIN uniswap_v3_pool_catalog p ON p.chain_id=e.chain_id AND p.pool=e.pool
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
LEFT JOIN uniswap_v3_liquidity_valuation v
  ON v.chain_id=e.chain_id AND v.tx_hash=e.tx_hash AND v.log_index=e.log_index;
