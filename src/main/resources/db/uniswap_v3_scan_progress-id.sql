ALTER TABLE uniswap_v3_scan_progress ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, DROP PRIMARY KEY, ADD PRIMARY KEY (id), ADD UNIQUE KEY uk_factory_scan (chain_id, factory, start_block);
