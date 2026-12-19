ALTER TABLE uniswap_v3_live_scan_progress ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, DROP PRIMARY KEY, ADD PRIMARY KEY (id), ADD UNIQUE KEY uk_live_scan (chain_id, factory);
