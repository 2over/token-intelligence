ALTER TABLE uniswap_v3_pool_catalog ADD COLUMN id BIGINT NOT NULL AUTO_INCREMENT FIRST, DROP PRIMARY KEY, ADD PRIMARY KEY (id), ADD UNIQUE KEY uk_pool_catalog (chain_id, factory, pool);
