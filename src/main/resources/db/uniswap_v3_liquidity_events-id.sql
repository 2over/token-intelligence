ALTER TABLE uniswap_v3_liquidity_events ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, DROP PRIMARY KEY, ADD PRIMARY KEY (id), ADD UNIQUE KEY uk_liquidity_log (chain_id, tx_hash, log_index);
