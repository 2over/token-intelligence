ALTER TABLE uniswap_v3_pool_created ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, DROP PRIMARY KEY, ADD PRIMARY KEY (id), ADD UNIQUE KEY uk_pool_created_log (chain_id, tx_hash, log_index);
