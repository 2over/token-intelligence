ALTER TABLE uniswap_v3_liquidity_scan_progress ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, DROP PRIMARY KEY, ADD PRIMARY KEY (id), ADD UNIQUE KEY uk_liquidity_scan (chain_id, pool);
