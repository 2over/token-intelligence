UPDATE uniswap_v3_liquidity_valuation v
JOIN uniswap_v3_liquidity_events e
    ON e.chain_id = v.chain_id AND e.tx_hash = v.tx_hash AND e.log_index = v.log_index
JOIN uniswap_v3_pool_catalog p
    ON p.chain_id = e.chain_id AND p.pool = e.pool
SET v.token0 = p.token0, v.token1 = p.token1
WHERE v.token0 IS NULL OR v.token1 IS NULL;
